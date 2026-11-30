package org.ruoyi.nail.reception.runtime;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.trace.constant.TraceConstants;
import org.ruoyi.nail.reception.ai.ReceptionContextAssembler;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.mapper.ReceptionRunMapper;
import org.ruoyi.nail.reception.mapper.ReceptionRunStepMapper;
import org.ruoyi.nail.reception.observability.ReceptionMetrics;
import org.ruoyi.nail.reception.observability.ReceptionTraceRecorder;
import org.ruoyi.nail.reception.policy.ReceptionPolicyEngine;
import org.ruoyi.nail.reception.rag.KnowledgeEvidence;
import org.ruoyi.nail.reception.service.ReceptionDecision;
import org.ruoyi.nail.reception.service.ReceptionHashes;
import org.ruoyi.nail.reception.service.ReceptionIntentRouter;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 接待 Agent 运行时（阶段 B 升级：透传 conversationId 让模型加载历史上下文）。
 *
 * <p>关于真实 token/cost 上报：</p>
 * <ul>
 *   <li>模型调用侧的 token 已被 {@link org.ruoyi.nail.reception.ai.RuoYiReceptionAnswerGenerator} 真实读取</li>
 *   <li>agent 工具循环路径的 token 由 {@link ReceptionRunContext} 在 loop 线程累计，
 *       decide 返回后回填 Run 表（模型调用预算 = modelCallBudget，为 0 时派生自 agentLoopMaxSteps + 1）</li>
 *   <li>estimatedCostCent 保留 0：无定价配置前成本由 Micrometer 统一聚合，不做落库估算</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class ReceptionAgentRuntime {
    private static final String PROMPT_VERSION = "reception-p0-v1";

    private final ReceptionPolicyEngine policyEngine;
    private final ReceptionIntentRouter router;
    private final ReceptionRunMapper runMapper;
    private final ReceptionRunStepMapper stepMapper;
    private final ReceptionProperties properties;
    private final ObjectMapper objectMapper;
    private final ReceptionMetrics metrics;
    private final ReceptionTraceRecorder traceRecorder;

    @Transactional(rollbackFor = Exception.class)
    public ReceptionDecision execute(String tenantId, Long conversationId, Long inboundMessageId,
                                     String question) {
        Date started = new Date();
        // 模型调用预算：显式 modelCallBudget 优先；否则派生自 agentLoopMaxSteps + 1（初始调用 + 每轮工具回访各一次）
        int modelCallBudget = properties.getModelCallBudget() > 0
            ? properties.getModelCallBudget()
            : properties.getAgentLoopMaxSteps() + 1;
        String requestId = ReceptionHashes.stableRequestId("run", tenantId, String.valueOf(inboundMessageId));
        ReceptionRunContext runContext = new ReceptionRunContext(tenantId, requestId,
            modelCallBudget, properties.getMaxToolCalls(), properties.getRunDeadline());
        ReceptionRun run = startRun(tenantId, conversationId, inboundMessageId, requestId, started);
        runContext.bindRunId(run.getId());
        runContext.bindInboundMessageId(inboundMessageId);
        String questionSummary = "questionSha256:"
            + ReceptionHashes.sha256(question == null ? "" : question).substring(0, 16);
        ReceptionTraceRecorder.Handle trace = traceRecorder.start(tenantId, conversationId, requestId,
            questionSummary);
        ReceptionTraceRecorder.NodeHandle traceNode = traceRecorder.beginNode(trace, questionSummary);
        ReceptionRunContextHolder.set(runContext);
        try {
            policyEngine.requireRuntimeEnabled();
            // 阶段 B：透传 conversationId，让路由器/模型能加载历史上下文
            ReceptionDecision decision = router.decide(tenantId, question, conversationId, runContext);
            if (decision.tools().size() > properties.getMaxToolCalls()) {
                decision = ReceptionDecision.handoff("POLICY", "这个问题需要店员确认，已经为您转接人工。",
                    "TOOL_BUDGET_EXCEEDED", "工具调用预算已耗尽", List.of("createHandoffTask"));
            }
            // 工具循环在 loop 线程累计的 token，经 Future.get 的 happens-before 对本线程可见
            run.setInputToken(runContext.inputTokens());
            run.setOutputToken(runContext.outputTokens());
            metrics.recordTokenUsage(tenantId, properties.getModelName(),
                runContext.inputTokens(), runContext.outputTokens());
            persistStep(runContext, run, decision, started);
            finishRun(run, decision, started);
            traceRecorder.finishNode(trace, traceNode, TraceConstants.STATUS_SUCCESS, decisionSummary(decision));
            traceRecorder.finish(trace, TraceConstants.STATUS_SUCCESS, "");

            // === 阶段 E：业务指标埋点 ===
            recordBusinessMetrics(tenantId, decision, started);

            return decision;
        } catch (RuntimeException failure) {
            ReceptionDecision fallback = ReceptionDecision.handoff("RUNTIME",
                "智能接待暂时不可用，我已经为您转接人工处理。", "RUNTIME_ERROR",
                "接待运行时故障（" + failure.getClass().getSimpleName() + "）", List.of("createHandoffTask"));
            persistStep(runContext, run, fallback, started);
            finishRun(run, fallback, started);
            traceRecorder.finishNode(trace, traceNode, TraceConstants.STATUS_ERROR,
                failure.getClass().getSimpleName());
            traceRecorder.finish(trace, TraceConstants.STATUS_ERROR, safeError(failure));

            // 阶段 E：异常也算一次决策（转人工），埋点
            recordBusinessMetrics(tenantId, fallback, started);
            metrics.recordDecisionLatency(tenantId, "error",
                System.currentTimeMillis() - started.getTime());

            return fallback;
        } finally {
            ReceptionRunContextHolder.clear();
        }
    }

    /** trace 输出摘要：只落意图/是否转人工/工具数，不落客户原文。 */
    private static String decisionSummary(ReceptionDecision decision) {
        return "intent=" + (decision.intent() == null ? "" : decision.intent())
            + ",handoff=" + decision.handoff()
            + ",toolCount=" + (decision.tools() == null ? 0 : decision.tools().size());
    }

    private static String safeError(RuntimeException failure) {
        String raw = failure.getMessage();
        String safe = ReceptionContextAssembler.mask(raw == null || raw.isBlank()
            ? failure.getClass().getSimpleName() : raw);
        return safe.length() <= 500 ? safe : safe.substring(0, 500);
    }

    /**
     * 阶段 E：根据决策结果上报业务指标。
     */
    private void recordBusinessMetrics(String tenantId, ReceptionDecision decision, Date started) {
        long latencyMs = System.currentTimeMillis() - started.getTime();
        // 路由来源：转人工/有响应/异常
        String route = decision.handoff() ? "handoff" : "reply";
        metrics.recordInbound(tenantId, decision.intent() == null ? "unknown" : decision.intent().toLowerCase());
        if (decision.handoff()) {
            metrics.recordHandoff(tenantId, decision.handoffTrigger() == null ? "unknown" : decision.handoffTrigger());
        }
        // 置信度（仅 reply 时上报；handoff 决策无置信度）
        if (!decision.handoff() && decision.confidence() > 0) {
            metrics.recordConfidence(tenantId, decision.confidence());
        }
        metrics.recordDecisionLatency(tenantId, route, latencyMs);
    }

    public void linkHandoff(String tenantId, Long inboundMessageId, Long handoffTaskId) {
        runMapper.update(null, com.baomidou.mybatisplus.core.toolkit.Wrappers.<ReceptionRun>lambdaUpdate()
            .eq(ReceptionRun::getTenantId, tenantId)
            .eq(ReceptionRun::getInboundMessageId, inboundMessageId)
            .set(ReceptionRun::getHandoffTaskId, handoffTaskId));
    }

    private ReceptionRun startRun(String tenantId, Long conversationId, Long inboundMessageId,
                                  String requestId, Date started) {
        ReceptionRun run = new ReceptionRun();
        run.setTenantId(tenantId);
        run.setConversationId(conversationId);
        run.setInboundMessageId(inboundMessageId);
        run.setRequestId(requestId);
        run.setStatus("RUNNING");
        run.setRoute("");
        run.setModelCode(properties.getModelName());
        run.setPromptVersion(PROMPT_VERSION);
        run.setStartedTime(started);
        // token 真实值在 decide 返回后由 RunContext 回填；成本由 Micrometer 统一聚合
        run.setInputToken(0);
        run.setOutputToken(0);
        run.setEstimatedCostCent(0);
        run.setFailureCode("");
        run.setFailureReason("");
        run.setTraceId(run.getRequestId());
        runMapper.insert(run);
        return run;
    }

    private void persistStep(ReceptionRunContext runContext, ReceptionRun run, ReceptionDecision decision,
                             Date started) {
        ReceptionRunStep step = new ReceptionRunStep();
        step.setTenantId(run.getTenantId());
        step.setRunId(run.getId());
        // 工具调用步骤先占用 1..N，最终决策步骤取 max+1，避免撞 uk(tenant_id, run_id, step_no)
        step.setStepNo(runContext.nextStepNo());
        step.setStepType(decision.handoff() ? "HANDOFF" : "REPLY");
        step.setCapability(decision.intent());
        step.setToolName(String.join(",", decision.tools()));
        step.setInputSummary("sha256:" + ReceptionHashes.sha256(run.getRequestId()).substring(0, 16));
        step.setOutputSummary(decision.handoff() ? decision.handoffTrigger() : "REPLY_ACCEPTED");
        step.setEvidenceJson(evidenceJson(decision.evidence()));
        step.setStatus(decision.handoff() ? "HANDOFF" : "SUCCESS");
        step.setLatencyMs(Math.max(0L, new Date().getTime() - started.getTime()));
        step.setFailureCode(decision.handoff() ? decision.handoffTrigger() : "");
        stepMapper.insert(step);
    }

    private void finishRun(ReceptionRun run, ReceptionDecision decision, Date started) {
        Date finished = new Date();
        run.setStatus(decision.handoff() ? "HANDOFF" : "COMPLETED");
        run.setRoute(decision.intent());
        run.setFinishedTime(finished);
        run.setLatencyMs(Math.max(0L, finished.getTime() - started.getTime()));
        run.setFailureCode(decision.handoff() ? decision.handoffTrigger() : "");
        run.setFailureReason(decision.handoff() ? truncate(decision.handoffReason(), 500) : "");
        runMapper.updateById(run);
    }

    private String evidenceJson(List<KnowledgeEvidence> evidence) {
        List<Map<String, Object>> summaries = evidence.stream().map(item -> {
            Map<String, Object> summary = new LinkedHashMap<>();
            summary.put("entryId", item.entryId());
            summary.put("version", item.version());
            summary.put("entryType", item.entryType());
            summary.put("score", item.score());
            return summary;
        }).toList();
        try {
            return objectMapper.writeValueAsString(summaries);
        } catch (JsonProcessingException failure) {
            return "[]";
        }
    }

    private static String truncate(String value, int max) {
        String masked = ReceptionContextAssembler.mask(value);
        return masked.length() <= max ? masked : masked.substring(0, max);
    }
}