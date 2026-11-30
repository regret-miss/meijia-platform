package org.ruoyi.nail.reception.tool;

import lombok.extern.slf4j.Slf4j;
import org.ruoyi.common.chat.model.ChatBudgetExceededException;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.common.trace.constant.TraceConstants;
import org.ruoyi.nail.reception.ai.ReceptionContextAssembler;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.mapper.ReceptionRunStepMapper;
import org.ruoyi.nail.reception.observability.ReceptionMetrics;
import org.ruoyi.nail.reception.observability.ReceptionTraceRecorder;
import org.ruoyi.nail.reception.policy.ReceptionPolicyEngine;
import org.ruoyi.nail.reception.policy.ReceptionPolicyViolationException;
import org.ruoyi.nail.reception.runtime.ReceptionRunContext;
import org.ruoyi.nail.reception.runtime.ReceptionRunContextHolder;
import org.ruoyi.nail.reception.runtime.ReceptionRunStep;
import org.ruoyi.nail.reception.service.ReceptionHashes;
import org.ruoyi.nail.shared.security.NailOperatorContext;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

/**
 * Single chokepoint for every reception tool call: policy gate, budget check
 * and per-call audit in one place.
 *
 * <p>With a thread-scoped {@link ReceptionRunContext} (agent loop path) each
 * call is budget-checked, then appended to {@code nail_reception_run_step} so
 * any wrong answer can be replayed tool by tool. Audit failures are logged and
 * swallowed — bookkeeping must never break the customer flow. Without a
 * context (keyword/RAG paths) behavior is exactly the pre-audit passthrough.</p>
 */
@Slf4j
@Component
public class ReceptionToolRegistry {
    private static final String STEP_TYPE_TOOL_CALL = "TOOL_CALL";

    private final Map<ReceptionCapability, ReceptionTool> tools;
    private final ReceptionPolicyEngine policyEngine;
    private final ReceptionRunStepMapper stepMapper;
    private final ReceptionMetrics metrics;
    private final ReceptionProperties properties;
    private final ExecutorService toolExecutor;
    private final ReceptionTraceRecorder traceRecorder;

    public ReceptionToolRegistry(List<ReceptionTool> registeredTools, ReceptionPolicyEngine policyEngine,
                                 ReceptionRunStepMapper stepMapper, ReceptionMetrics metrics,
                                 ReceptionProperties properties,
                                 @Qualifier("nailReceptionToolExecutor") ExecutorService toolExecutor,
                                 ReceptionTraceRecorder traceRecorder) {
        EnumMap<ReceptionCapability, ReceptionTool> indexed = new EnumMap<>(ReceptionCapability.class);
        for (ReceptionTool tool : registeredTools) {
            if (indexed.put(tool.capability(), tool) != null) {
                throw new IllegalStateException("Duplicate reception capability: " + tool.capability());
            }
        }
        this.tools = Map.copyOf(indexed);
        this.policyEngine = policyEngine;
        this.stepMapper = stepMapper;
        this.metrics = metrics;
        this.properties = properties;
        if (toolExecutor == null) {
            // 没有池就没有单次时限：宁可启动期失败，也不接受"无限期同步执行"这种静默退化
            throw new IllegalStateException("nailReceptionToolExecutor is required: reception tools must run under "
                + "an explicit per-call timeout, refusing to fall back to unbounded in-thread execution");
        }
        this.toolExecutor = toolExecutor;
        this.traceRecorder = traceRecorder;
    }

    /** 已注册能力快照：启动期护栏与装配校验的唯一事实来源，避免各处手工枚举工具清单。 */
    public Set<ReceptionCapability> registeredCapabilities() {
        return tools.keySet();
    }

    public ReceptionToolResult execute(ReceptionCapability capability, ReceptionToolRequest request) {
        ReceptionRunContext runContext = ReceptionRunContextHolder.current();
        // 预算在进入策略/业务逻辑前判定：超限不得再触发任何查询或模型消耗
        if (runContext != null && !runContext.tryAcquireToolCall()) {
            metrics.event("tool_budget_exhausted", request.tenantId());
            throw new ChatBudgetExceededException("reception tool budget exhausted: " + capability);
        }
        // 绝对 deadline 同样是进入策略/业务逻辑前的门禁：剩余预算耗尽即拒绝执行，直接按工具失败处理
        if (runContext != null && runContext.deadlineExhausted()) {
            metrics.event("tool_deadline_exhausted", request.tenantId());
            throw new ReceptionToolTimeoutException(capability,
                "run deadline exceeded before " + capability + " call");
        }
        long startedNanos = System.nanoTime();
        String status = "SUCCESS";
        String failureCode = "";
        ReceptionToolResult result = null;
        try {
            policyEngine.requireCapability(capability, request.tenantId());
            ReceptionTool tool = tools.get(capability);
            if (tool == null) {
                throw new IllegalArgumentException("Reception capability is not registered: " + capability);
            }
            if (request.tenantId() == null || request.tenantId().isBlank()) {
                throw new IllegalArgumentException("Tenant context is required for reception tools");
            }
            ReceptionTraceRecorder.NodeHandle toolNode = traceBegin(capability, request);
            try {
                result = invokeWithTimeout(capability, request, tool, runContext);
                traceFinish(toolNode, TraceConstants.STATUS_SUCCESS,
                    result == null ? "empty" : "contentChars=" + result.content().length());
            } catch (RuntimeException toolFailure) {
                traceFinish(toolNode, TraceConstants.STATUS_ERROR,
                    toolFailure.getClass().getSimpleName());
                throw toolFailure;
            }
            return result;
        } catch (ReceptionPolicyViolationException violation) {
            status = "POLICY_BLOCKED";
            failureCode = violation.getMessage() == null ? "POLICY_BLOCKED" : violation.getMessage();
            throw violation;
        } catch (ReceptionToolTimeoutException timeout) {
            status = "TIMED_OUT";
            failureCode = "TOOL_TIMEOUT";
            throw timeout;
        } catch (RuntimeException failure) {
            status = "FAILED";
            failureCode = failure.getClass().getSimpleName();
            throw failure;
        } finally {
            recordStep(runContext, capability, request, result, status, failureCode, startedNanos);
        }
    }

    private void traceFinish(ReceptionTraceRecorder.NodeHandle node, String status, String summary) {
        if (traceRecorder != null) {
            traceRecorder.finishChildNode(node, status, summary);
        }
    }

    /**
     * 工具级 trace 子节点：仅在调用线程已处于活跃 trace（接待 worker）时生效；
     * agent 工具循环跑在独立线程上（无 TraceContext），工具审计以 run_step 为准。
     */
    private ReceptionTraceRecorder.NodeHandle traceBegin(ReceptionCapability capability,
                                                         ReceptionToolRequest request) {
        if (traceRecorder == null) {
            return null;
        }
        String summary = "capability=" + capability + ",questionSha256:"
            + ReceptionHashes.sha256(request.question() == null ? "" : request.question())
                .substring(0, 12);
        return traceRecorder.beginChildNode("tool-call", "TOOL_CALL", ReceptionToolRegistry.class.getName(),
            "execute", summary);
    }

    /**
     * Codex timeout_ms 模式：工具在专属池执行并受单次时限约束。
     * 超时/池拒绝都按失败处理——不把"慢"伪装成"没有数据"。
     *
     * <p>时限来源：按工具名的显式配置（{@code nail.reception.tool-timeouts}）优先，
     * 否则回落全局 {@code nail.reception.tool-timeout}；run 剩余预算不足时收紧为剩余预算，
     * 保证工具不会越过 run 的绝对 deadline。</p>
     *
     * <p><strong>租户与操作人上下文</strong>：池线程没有 HTTP/登录上下文，工具（如预约创建）下游的
     * {@code TenantFeatureGuard} 会读到空租户而拒绝执行，审计字段也会丢操作人。因此提交前在调用线程
     * 取租户与操作人快照，工具线程内用 {@code TenantHelper.dynamic} / {@link NailOperatorContext#call}
     * 恢复、finally 清理——不走 static 传递，避免池化线程把上一个 run 的上下文泄漏给下一个。</p>
     *
     * <p>为什么用有界执行而不是驱动级超时：已注册工具的下游都是共用基础设施——
     * MyBatis mapper 走公共数据源、LangChain4j 检索走共享 Jedis 连接池，
     * 它们的 socket 超时不受本模块管辖（改它们会波及全站）。因此统一在此处
     * {@code Future.get(时限)} + {@code cancel(true)} 兜底：慢 Redis/DB 只影响本次工具调用，
     * 不会拖住 agent 循环。注意 {@code cancel(true)} 只对可中断的等待生效，
     * JDBC/Redis 的阻塞 IO 不保证响应中断——超时后下游仍可能跑完并产生副作用。</p>
     */
    private ReceptionToolResult invokeWithTimeout(ReceptionCapability capability, ReceptionToolRequest request,
                                                  ReceptionTool tool, ReceptionRunContext runContext) {
        long configuredMillis = properties.resolveToolTimeout(capability.name()).toMillis();
        long remainingMillis = runContext == null ? Long.MAX_VALUE : runContext.remaining().toMillis();
        long timeoutMillis = Math.min(configuredMillis, remainingMillis);
        // 由 run 剩余预算（而非工具自身时限）决定上限时，超时归因是"deadline 耗尽"，
        // 必须与工具自身变慢分开上报，否则无法判断该收紧配置还是排查工具
        boolean deadlineBound = remainingMillis < configuredMillis;
        if (timeoutMillis <= 0) {
            // 与 execute() 的门禁互补：并发下检查与提交之间预算可能刚好耗尽
            metrics.event("tool_deadline_exhausted", request.tenantId());
            throw new ReceptionToolTimeoutException(capability,
                capability + " 剩余预算已耗尽，拒绝发起下游调用");
        }
        String tenantSnapshot = TenantHelper.getTenantId();
        // 操作人同样必须在调用线程取快照：店员"确认预约草稿"是在带登录态的 HTTP 线程发起，
        // 工具跑在池线程上，Sa-Token 上下文不存在会让下游的 operator_id/owner_id 等显式操作人字段
        // 变成 null（框架自动填充的 create_by 则退化为 -1=无用户），审计里就看不出是谁确认的
        Long operatorSnapshot = NailOperatorContext.currentUserId();
        Future<ReceptionToolResult> pending;
        try {
            pending = toolExecutor.submit(() -> NailOperatorContext.call(operatorSnapshot,
                () -> withTenantContext(tenantSnapshot, () -> tool.execute(request))));
        } catch (RuntimeException rejected) {
            metrics.event("tool_rejected", request.tenantId());
            throw new ReceptionToolTimeoutException(capability,
                "tool executor rejected: " + rejected.getClass().getSimpleName());
        }
        try {
            return pending.get(timeoutMillis, TimeUnit.MILLISECONDS);
        } catch (TimeoutException exceeded) {
            pending.cancel(true);
            metrics.event(deadlineBound ? "tool_deadline_exhausted" : "tool_timeout", request.tenantId());
            throw new ReceptionToolTimeoutException(capability, deadlineBound
                ? capability + " 超过 run 剩余预算 " + timeoutMillis + "ms 未返回"
                : capability + " 超过 " + timeoutMillis + "ms 未返回");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            pending.cancel(true);
            throw new ReceptionToolTimeoutException(capability, capability + " 调用被中断");
        } catch (ExecutionException failed) {
            Throwable cause = failed.getCause();
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IllegalStateException("reception tool failed: " + capability, cause);
        }
    }

    /**
     * 在工具线程内恢复提交线程的租户上下文；快照为空（无租户环境）时保持原样。
     * {@code TenantHelper.dynamic} 在 finally 清理，池化线程不会残留租户。
     */
    private static ReceptionToolResult withTenantContext(String tenantId, Supplier<ReceptionToolResult> action) {
        if (tenantId == null || tenantId.isBlank()) {
            return action.get();
        }
        return TenantHelper.dynamic(tenantId, action);
    }

    /**
     * Appends one TOOL_CALL audit row. Must never throw: the finally block runs
     * on the customer path, and a lost audit row is preferable to a broken reply.
     */
    private void recordStep(ReceptionRunContext runContext, ReceptionCapability capability,
                            ReceptionToolRequest request, ReceptionToolResult result,
                            String status, String failureCode, long startedNanos) {
        if (runContext == null) {
            return;
        }
        long latencyMs = (System.nanoTime() - startedNanos) / 1_000_000;
        try {
            ReceptionRunStep step = new ReceptionRunStep();
            step.setTenantId(runContext.tenantId());
            step.setRunId(runContext.runId());
            step.setStepNo(runContext.nextStepNo());
            step.setStepType(STEP_TYPE_TOOL_CALL);
            step.setCapability(capability.name());
            step.setToolName(capability.name());
            step.setInputSummary(truncate(ReceptionContextAssembler.mask(
                request.question() + (request.entryType() == null ? "" : "|" + request.entryType())), 255));
            step.setOutputSummary(result == null
                ? "THROWN"
                : (result.empty() ? "(empty)" : truncate(ReceptionContextAssembler.mask(result.content()), 255)));
            step.setEvidenceJson("[]");
            step.setStatus(status);
            step.setLatencyMs(Math.max(0L, latencyMs));
            step.setFailureCode(failureCode == null ? "" : truncate(failureCode, 64));
            stepMapper.insert(step);
        } catch (RuntimeException auditFailure) {
            log.warn("Reception tool step audit failed, capability={}, runId={}",
                capability, runContext.runId(), auditFailure);
        }
        metrics.event("tool_call", runContext.tenantId());
        metrics.duration("tool_call", runContext.tenantId(), System.nanoTime() - startedNanos);
    }

    private static String truncate(String value, int max) {
        String safe = value == null ? "" : value;
        return safe.length() <= max ? safe : safe.substring(0, max);
    }
}
