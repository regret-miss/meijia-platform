package org.ruoyi.nail.reception.service;

import lombok.extern.slf4j.Slf4j;
import org.ruoyi.nail.reception.ai.ConversationContextLoader;
import org.ruoyi.nail.reception.ai.ConversationSummarizer;
import org.ruoyi.nail.reception.ai.ReceptionContextAssembler;
import org.ruoyi.nail.reception.ai.ReceptionOutputValidator;
import org.ruoyi.nail.reception.observability.ReceptionMetrics;
import org.ruoyi.nail.reception.observability.ReceptionTraceRecorder;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.rag.KnowledgeEvidence;
import org.ruoyi.nail.reception.runtime.ReceptionRunContext;
import org.ruoyi.nail.reception.runtime.ReceptionRunContextHolder;
import org.ruoyi.nail.reception.tool.ReceptionAgentFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 接待 Agent 执行器（阶段 C）。
 *
 * <p>从 {@link ReceptionIntentRouter} 拆出，负责"模型自主工具调用"这一条增强路径，
 * 让 Router 回归"路由"的单一职责，避免依赖膨胀。</p>
 *
 * <p>职责边界：</p>
 * <ul>
 *   <li>加载多轮上下文 + 摘要</li>
 *   <li>驱动 {@link ReceptionAgentFactory} 完成一次带工具的对话</li>
 *   <li>用 {@link ReceptionOutputValidator} 校验输出</li>
 *   <li>任何失败都返回 null，由 Router 回落其它路径</li>
 * </ul>
 *
 * <p>预算与中断：整个工具循环跑在专用线程池（nailAgentLoopExecutor）上，
 * 超时后 {@code cancel(true)} 强制中断底层任务——超时不是"不再等待"，
 * 而是主动终止，避免慢供应商/慢工具长期占用接待线程。
 * 等待上限取 {@code model-timeout} 与 run 剩余预算的较小值，且上下文加载完成后重算一次
 * （无超时的 DB 读取同样必须受绝对 deadline 约束）：预算耗尽时不提交循环，
 * 直接复用同一条超时降级路径（{@code agent_loop_deadline_exhausted} +
 * {@code agent_loop_timeout} + 返回 null，便于区分 run deadline 与模型自身超时）。</p>
 */
@Slf4j
@Service
public class ReceptionAgentExecutor {

    private final ReceptionAgentFactory agentFactory;
    private final ConversationContextLoader contextLoader;
    private final ConversationSummarizer summarizer;
    private final ReceptionContextAssembler contextAssembler;
    private final ReceptionOutputValidator outputValidator;
    private final ReceptionMetrics metrics;
    private final ReceptionProperties properties;
    private final ExecutorService loopExecutor;
    private final ReceptionTraceRecorder traceRecorder;

    public ReceptionAgentExecutor(
        ReceptionAgentFactory agentFactory,
        ConversationContextLoader contextLoader,
        ConversationSummarizer summarizer,
        ReceptionContextAssembler contextAssembler,
        ReceptionOutputValidator outputValidator,
        ReceptionMetrics metrics,
        ReceptionProperties properties,
        @Qualifier("nailAgentLoopExecutor") ExecutorService loopExecutor,
        ReceptionTraceRecorder traceRecorder) {
        this.agentFactory = agentFactory;
        this.contextLoader = contextLoader;
        this.summarizer = summarizer;
        this.contextAssembler = contextAssembler;
        this.outputValidator = outputValidator;
        this.metrics = metrics;
        this.properties = properties;
        this.loopExecutor = loopExecutor;
        this.traceRecorder = traceRecorder;
    }

    /**
     * 执行一次 Agent 工具循环。
     *
     * @param runContext 预算与 token 核算上下文；工具循环内由 ThreadLocal 传递给装饰器与工具注册表
     * @return 成功返回决策；失败/模型不可用/输出被拒返回 null，由调用方回落
     */
    public ReceptionDecision execute(String tenantId, String question, Long conversationId,
                                     ReceptionRunContext runContext) {
        try {
            // 等待上限 = model-timeout 与 run 剩余预算取小；预算已耗尽时不加载上下文、不提交循环，
            // 直接走既有超时降级（agent_loop_* + 返回 null 由路由回落其它路径）
            if (effectiveModelWaitMillis(runContext) <= 0) {
                recordWaitExhausted(tenantId, runContext);
                return null;
            }
            Long excludeMessageId = runContext == null ? null : runContext.inboundMessageId();
            List<ConversationContextLoader.ConversationTurn> history = conversationId == null
                ? Collections.emptyList()
                : (excludeMessageId == null
                    ? contextLoader.loadRecentTurns(tenantId, conversationId)
                    : contextLoader.loadRecentTurns(tenantId, conversationId, excludeMessageId));
            // 上下文加载是没有超时的 DB 读取：加载后必须重算剩余预算，否则绝对 deadline 可以被它越过
            long waitMillis = effectiveModelWaitMillis(runContext);
            if (waitMillis <= 0) {
                recordWaitExhausted(tenantId, runContext);
                return null;
            }
            String summary = summarizer.summarize(history);
            String context = buildContext(history, summary);

            // AiServices drives the provider-side tool loop. Bound the whole call
            // so a slow provider/tool cannot occupy a reception worker forever.
            ReceptionAgentFactory.AgentChatOutcome outcome;
            java.util.concurrent.Future<ReceptionAgentFactory.AgentChatOutcome> pending = null;
            try {
                // 循环线程无 TraceContext：显式把 worker 的 trace 快照带入，循环内的工具/模型
                // 分段才能挂在 trace 树的 agent-loop 节点之下
                ReceptionTraceRecorder.TraceSnapshot traceSnapshot = traceRecorder.capture();
                pending = loopExecutor.submit(() -> {
                    traceRecorder.enterLoop(traceSnapshot);
                    // cancel(true) 中断可能打断任意代码，ThreadLocal 必须在 finally 清理，
                    // 否则池化线程会把预算状态泄漏给下一个 run
                    ReceptionRunContextHolder.set(runContext);
                    try {
                        ReceptionAgentFactory.AgentChatOutcome res = agentFactory.chatWithOutcome(
                            tenantId, question, context, conversationId);
                        if (res != null) {
                            return res;
                        }
                        String fallbackReply = agentFactory.chat(tenantId, question, context, conversationId);
                        if (fallbackReply == null) {
                            fallbackReply = agentFactory.chat(tenantId, question, context);
                        }
                        return fallbackReply == null ? null : ReceptionAgentFactory.AgentChatOutcome.replyOnly(fallbackReply);
                    } finally {
                        ReceptionRunContextHolder.clear();
                        traceRecorder.exitLoop();
                    }
                });
                outcome = pending.get(waitMillis, TimeUnit.MILLISECONDS);
            } catch (TimeoutException timeout) {
                if (pending != null) {
                    pending.cancel(true);
                }
                recordWaitExhausted(tenantId, runContext);
                return null;
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                metrics.event("agent_loop_interrupted", tenantId);
                return null;
            } catch (java.util.concurrent.ExecutionException failed) {
                metrics.event("agent_loop_error", tenantId);
                return null;
            }
            String reply = outcome == null ? null : outcome.reply();
            if (reply == null || reply.isBlank()) {
                if (outcome != null && outcome.handoffRequested()) {
                    metrics.event("agent_loop_handoff", tenantId);
                    return ReceptionDecision.handoff("AGENT_HANDOFF",
                        "这个问题需要店员亲自协助您，我已经为您转接人工处理。",
                        "AGENT_INITIATED", outcome.handoffReason(),
                        List.of("agentLoop", "createHandoffTask"));
                }
                metrics.event("agent_loop_empty", tenantId);
                return null;
            }
            // Agent 主动调用了 createHandoffTask 工具：必须返回 handoff=true，让主流程落库完整工单并切 HANDOFF 态
            if (outcome.handoffRequested()) {
                metrics.event("agent_loop_handoff", tenantId);
                return ReceptionDecision.handoff("AGENT_HANDOFF", reply.trim(),
                    "AGENT_INITIATED", outcome.handoffReason(),
                    List.of("agentLoop", "createHandoffTask"));
            }
            // 重复回路防护：仅当「客户复读同一问题 + 模型给出与上一轮完全相同的回复」时判定兜圈转人工，
            // 避免误伤"客户复问、模型给出相同正确回答"的正常场景
            if (repeatsLastExchange(history, question, reply)) {
                metrics.event("agent_repeat_detected", tenantId);
                return ReceptionDecision.handoff("AGENT_REPEAT", "这个问题我需要店员亲自跟您确认，已经为您转接人工处理。",
                    "REPEAT_DETECTED", "客户复读且智能回复与上一轮一致，自动转人工",
                    List.of("agentLoop", "createHandoffTask"));
            }

            // 将本轮 Agent 调用工具返回的真实数据作为证据传入输出校验器，避免合法价格被误杀
            List<KnowledgeEvidence> toolEvidence = toToolEvidence(outcome.toolOutputs());
            ReceptionOutputValidator.ValidationResult validation = outputValidator.validate(reply, toolEvidence);
            if (!validation.accepted()) {
                // 拒绝原因必须可复盘：掩码摘录足够定位（超长/编造价格/内部泄露），不落全量原文
                log.warn("Agent output rejected: {}, replyChars={}, maskedExcerpt={}",
                    validation.failureCode(), reply.length(),
                    ReceptionContextAssembler.mask(reply.length() > 200 ? reply.substring(0, 200) : reply));
                metrics.recordOutputRejected(tenantId, validation.failureCode());
                return null;
            }
            metrics.event("agent_loop_reply", tenantId);
            return ReceptionDecision.reply("AGENT", validation.content(), List.of("agentLoop"));
        } catch (RuntimeException failure) {
            log.warn("Agent loop failed, fall back", failure);
            metrics.event("agent_loop_error", tenantId);
            return null;
        }
    }

    /**
     * 模型调用等待上限（毫秒）：整循环 {@code model-timeout} 与 run 剩余预算取小，
     * 保证 agent 循环不会越过 run 的绝对 deadline。
     */
    private long effectiveModelWaitMillis(ReceptionRunContext runContext) {
        long configured = properties.getModelTimeout().toMillis();
        if (runContext == null) {
            return configured;
        }
        long remaining = runContext.remaining().toMillis();
        return Math.min(configured, remaining);
    }

    /**
     * 等待上限耗尽的原因上报：由 run 剩余预算收紧时归因 deadline，否则归因模型/工具自身超时。
     * 两者必须分开，否则无法判断该排查模型供应商还是 run 预算配置。
     */
    private void recordWaitExhausted(String tenantId, ReceptionRunContext runContext) {
        boolean deadlineBound = runContext != null
            && runContext.remaining().toMillis() < properties.getModelTimeout().toMillis();
        metrics.event(deadlineBound ? "agent_loop_deadline_exhausted" : "agent_loop_timeout", tenantId);
    }

    private String buildContext(List<ConversationContextLoader.ConversationTurn> history, String summary) {
        StringBuilder ctx = new StringBuilder();
        if (summary != null && !summary.isBlank()) {
            ctx.append(summary).append("\n");
        }
        if (history != null && !history.isEmpty()) {
            ctx.append("历史对话（最近 ").append(history.size()).append(" 轮）：\n");
            for (ConversationContextLoader.ConversationTurn turn : history) {
                ctx.append(turn.role()).append(": ").append(turn.content()).append("\n");
            }
        }
        return ctx.toString();
    }

    private static List<KnowledgeEvidence> toToolEvidence(List<String> toolOutputs) {
        if (toolOutputs == null || toolOutputs.isEmpty()) {
            return List.of();
        }
        java.util.ArrayList<KnowledgeEvidence> list = new java.util.ArrayList<>(toolOutputs.size());
        for (int i = 0; i < toolOutputs.size(); i++) {
            String output = toolOutputs.get(i);
            if (output != null && !output.isBlank()) {
                list.add(new KnowledgeEvidence((long) -(i + 1), 1, "TOOL_OUTPUT", output, "TOOL", 1.0D));
            }
        }
        return list;
    }

    private static boolean repeatsLastExchange(List<ConversationContextLoader.ConversationTurn> history,
                                               String question, String reply) {
        if (history == null || history.size() < 2) {
            return false;
        }
        int end = history.size() - 1;
        // 防御性过滤：如果历史末尾混入了当前这条刚落库的 user 消息，先回退一位
        if ("user".equalsIgnoreCase(history.get(end).role())
            && normalize(history.get(end).content()).equals(normalize(question))) {
            end--;
        }
        if (end < 1) {
            return false;
        }
        ConversationContextLoader.ConversationTurn last = history.get(end);
        ConversationContextLoader.ConversationTurn previous = history.get(end - 1);
        if (!"assistant".equalsIgnoreCase(last.role()) || !"user".equalsIgnoreCase(previous.role())) {
            return false;
        }
        return normalize(previous.content()).equals(normalize(question))
            && normalize(last.content()).equals(normalize(reply));
    }

    private static String normalize(String value) {
        return value == null ? ""
            : value.toLowerCase(Locale.ROOT).replaceAll("[\\p{P}\\p{S}\\s]", "");
    }
}
