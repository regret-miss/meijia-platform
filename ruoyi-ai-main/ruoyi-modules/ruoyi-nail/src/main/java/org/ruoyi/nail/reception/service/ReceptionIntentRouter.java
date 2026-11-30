package org.ruoyi.nail.reception.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.common.trace.constant.TraceConstants;
import org.ruoyi.nail.reception.ai.GeneratedReceptionAnswer;
import org.ruoyi.nail.reception.ai.ReceptionAnswerGenerator;
import org.ruoyi.nail.reception.ai.ReceptionIntentClassifier;
import org.ruoyi.nail.reception.ai.ReceptionIntentResult;
import org.ruoyi.nail.reception.ai.ReceptionModelUnavailableException;
import org.ruoyi.nail.reception.ai.ReceptionOutputValidator;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.observability.ReceptionMetrics;
import org.ruoyi.nail.reception.observability.ReceptionTraceRecorder;
import org.ruoyi.nail.reception.rag.KnowledgeEvidence;
import org.ruoyi.nail.reception.runtime.ReceptionRunContext;
import org.ruoyi.nail.reception.tool.ReceptionCapability;
import org.ruoyi.nail.reception.tool.ReceptionToolRegistry;
import org.ruoyi.nail.reception.tool.ReceptionToolRequest;
import org.ruoyi.nail.reception.tool.ReceptionToolResult;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;

/**
 * 接待意图路由器（阶段 A 增强版）。
 *
 * <p>原有逻辑全部保留。新增：关键词未命中且 {@code intentModelEnabled=true} 时，
 * 调一次结构化分类器补漏；分类器失败/不可信时回落原 OPEN_QUESTION 路径。</p>
 *
 * <p>关键词快速通道优先于一切；模型仅作"补漏"。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReceptionIntentRouter {
    private static final List<String> PRICE = List.of("多少钱", "价格", "价位", "收费", "怎么卖", "￥", "¥");
    private static final List<String> SCHEDULE = List.of("有空", "空档", "能约", "预约", "排班", "哪天", "什么时候可以");
    private static final List<String> APPOINTMENT_DIRECT = List.of("我想预约", "我要预约", "帮我预约", "预约到店", "想约个", "约一下");
    private static final List<String> SCHEDULE_QUERY_HINTS = List.of("有空", "空档", "排班", "有哪些", "吗", "？", "?");
    private static final List<String> APPOINTMENT_CANCEL = List.of("不约了", "取消预约", "算了不约", "暂不预约");
    private static final List<String> ADDRESS = List.of("地址", "在哪里", "怎么走", "位置");
    private static final List<String> HOURS = List.of("几点开门", "几点关门", "营业时间", "几点营业");
    private static final List<String> ORDER = List.of("我的订单", "订单进度", "发货了吗", "什么时候发货",
        "快递单号", "运单号", "物流", "做到哪", "制作进度", "质检", "没收到", "查订单", "查一下订单");
    private static final List<String> HAND_PROFILE = List.of("我的手寸", "我的尺码", "手部档案", "手部测量",
        "测量手部", "甲床尺寸", "甲片尺寸", "适合什么码", "选甲型");
    /** 阶段 A 补漏：分类器结果需达到这个置信度才被采纳。低于此值回落关键词未命中分支。 */
    private static final double INTENT_CLASSIFIER_THRESHOLD = 0.55D;

    private final ReceptionToolRegistry toolRegistry;
    private final ReceptionAnswerGenerator answerGenerator;
    private final ReceptionOutputValidator outputValidator;
    private final ReceptionIntentClassifier intentClassifier;
    private final ReceptionMetrics metrics;
    private final ReceptionAgentExecutor agentExecutor;
    private final ReceptionProperties properties;
    private final AppointmentFlowOrchestrator appointmentOrchestrator;
    private final ReceptionTenantModeService tenantModeService;
    private final ReceptionTraceRecorder traceRecorder;

    public ReceptionDecision decide(String tenantId, String question) {
        return decide(tenantId, question, null, null);
    }

    /**
     * 阶段 B：传入 conversationId 以加载多轮上下文。
     * 调用方传 null 时与原行为一致。
     */
    public ReceptionDecision decide(String tenantId, String question, Long conversationId) {
        return decide(tenantId, question, conversationId, null);
    }

    /**
     * 升级版：透传 {@link ReceptionRunContext}，用于 agent 循环的预算核算与
     * 预约草稿的 requestId 幂等。context 为 null 时预算与幂等增强自动关闭。
     */
    public ReceptionDecision decide(String tenantId, String question, Long conversationId,
                                    ReceptionRunContext runContext) {
        String normalized = question == null ? "" : question.trim().toLowerCase(Locale.ROOT);
        if (containsAny(normalized, properties.getSensitiveKeywords())) {
            return sensitive(tenantId);
        }
        // 多轮预约会话续接：若当前会话正在收集预约槽位，优先续接，避免被拆成全新开放问题断链
        if (conversationId != null && appointmentOrchestrator.hasActiveSession(tenantId, conversationId)) {
            if (containsAny(normalized, APPOINTMENT_CANCEL)) {
                appointmentOrchestrator.cancelSession(tenantId, conversationId);
                return ReceptionDecision.reply("APPOINTMENT_CANCEL", "好的，已为您取消本次预约登记，有需要随时告诉我。",
                    List.of("appointmentFlow"));
            }
            if (!containsAny(normalized, PRICE) && !containsAny(normalized, ADDRESS)
                && !containsAny(normalized, HOURS) && !containsAny(normalized, ORDER)) {
                ReceptionIntentResult slotClassified = null;
                try {
                    slotClassified = intentClassifier.classify(tenantId, question);
                } catch (RuntimeException ignored) {
                }
                return continueAppointmentFlow(tenantId, conversationId, question, slotClassified, runContext);
            }
        }
        if (containsAny(normalized, PRICE)) {
            return price(tenantId, normalized);
        }
        // 明确表达"我想预约/我要预约"且非纯查空档提问时，进入多轮预约编排而非静态排班列表
        if (conversationId != null && containsAny(normalized, APPOINTMENT_DIRECT)
            && !containsAny(normalized, SCHEDULE_QUERY_HINTS)) {
            ReceptionIntentResult classified = null;
            try {
                classified = intentClassifier.classify(tenantId, question);
            } catch (RuntimeException ignored) {
            }
            return continueAppointmentFlow(tenantId, conversationId, question, classified, runContext);
        }
        if (containsAny(normalized, SCHEDULE)) {
            return schedule(tenantId);
        }
        if (containsAny(normalized, ADDRESS)) {
            return storeInfo(tenantId, normalized, "ADDRESS", "门店地址");
        }
        if (containsAny(normalized, HOURS)) {
            return storeInfo(tenantId, normalized, "BUSINESS_HOURS", "营业时间");
        }
        if (containsAny(normalized, ORDER)) {
            return orderProgress(tenantId, question, conversationId);
        }
        if (containsAny(normalized, HAND_PROFILE)) {
            return handProfile(tenantId, question, conversationId);
        }

        // === 阶段 C：Agent 工具循环（最高级增强路径，默认关闭）===
        // RULES_ONLY 租户直接跳过，省掉无谓的上下文加载（工厂侧仍有二次拦截兜底）
        if (properties.isAgentLoopEnabled() && !tenantModeService.isRulesOnly(tenantId)) {
            ReceptionTraceRecorder.NodeHandle agentNode = traceBegin("agent-loop", "AGENT_LOOP",
                nodeSummary(question));
            ReceptionDecision agentResult = agentExecutor.execute(tenantId, question, conversationId, runContext);
            traceRecorder.finishChildNode(agentNode, TraceConstants.STATUS_SUCCESS,
                agentResult == null ? "no_result_handoff" : "intent=" + agentResult.intent());
            if (agentResult != null) {
                return agentResult;
            }
        }

        // === 阶段 A 补漏点：关键词全部未命中时，先问一次模型 ===
        ReceptionIntentResult classified = null;
        ReceptionTraceRecorder.NodeHandle classifyNode = traceBegin("intent-classify", "INTENT_CLASSIFY",
            nodeSummary(question));
        try {
            classified = intentClassifier.classify(tenantId, question);
            traceRecorder.finishChildNode(classifyNode, TraceConstants.STATUS_SUCCESS,
                classified == null ? "null" : "category=" + classified.category());
        } catch (RuntimeException failure) {
            traceRecorder.finishChildNode(classifyNode, TraceConstants.STATUS_ERROR,
                failure.getClass().getSimpleName());
            log.debug("Intent classifier threw, fall back to OPEN_QUESTION", failure);
            classified = null;
        }
        if (classified != null && classified.isAccepted(INTENT_CLASSIFIER_THRESHOLD)) {
            ReceptionDecision routed = routeByClassifier(tenantId, question, normalized, classified,
                conversationId, runContext);
            if (routed != null) {
                return routed;
            }
        }

        // === 原有逻辑完全保留：兜底走 RAG 检索 + 模型生成 ===
        return openQuestionFallback(tenantId, question, conversationId);
    }

    /**
     * 根据模型分类结果路由。任一分支若不能处理（如 PRICE 但工具空），返回 null 让上层继续走 OPEN_QUESTION。
     */
    private ReceptionDecision routeByClassifier(String tenantId, String question, String normalized,
                                                ReceptionIntentResult classified, Long conversationId,
                                                ReceptionRunContext runContext) {
        switch (classified.category()) {
            case SENSITIVE:
                return sensitive(tenantId);
            case PRICE:
                return price(tenantId, normalized);
            case SCHEDULE:
                return schedule(tenantId);
            case ADDRESS:
                return storeInfo(tenantId, normalized, "ADDRESS", "门店地址");
            case BUSINESS_HOURS:
                return storeInfo(tenantId, normalized, "BUSINESS_HOURS", "营业时间");
            case ORDER_PROGRESS:
                return orderProgress(tenantId, question, conversationId);
            case APPOINTMENT_INTENT:
                return appointmentFlow(tenantId, conversationId, classified, runContext);
            case CHITCHAT:
                return ReceptionDecision.reply("CHITCHAT", "您好，有什么可以帮您的吗？",
                    List.of("intentClassifier"));
            case KNOWLEDGE:
            case UNKNOWN:
            default:
                // UNKNOWN 不可信；KNOWLEDGE 走下方兜底。
                return null;
        }
    }

    private ReceptionDecision sensitive(String tenantId) {
        metrics.recordSensitiveHit(tenantId);
        return ReceptionDecision.handoff("SENSITIVE", "这件事需要店员立即协助，我已经为您转接人工处理。",
            "SENSITIVE_INTENT", "客户消息涉及投诉、退款或人身风险", List.of("createHandoffTask"));
    }

    private ReceptionDecision continueAppointmentFlow(String tenantId, Long conversationId, String rawQuestion,
                                                      ReceptionIntentResult classified, ReceptionRunContext runContext) {
        try {
            AppointmentFlowOrchestrator.StepResult result = appointmentOrchestrator.continueWithText(
                tenantId, conversationId, rawQuestion, classified, runContext == null ? null : runContext.requestId());
            return switch (result.step()) {
                case WAIT_CONFIRM -> ReceptionDecision.handoff("APPOINTMENT_CONFIRM", result.reply(),
                    "APPOINTMENT_NEEDS_STAFF_CONFIRMATION", "预约草稿待店员确认，尚未锁定时段",
                    List.of("appointmentFlow", "createHandoffTask"));
                case ASK_CUSTOMER, ASK_SERVICE, ASK_TIME ->
                    ReceptionDecision.reply("APPOINTMENT_ASK", result.reply(),
                        List.of("appointmentFlow"));
            };
        } catch (RuntimeException failure) {
            log.warn("Appointment flow continuation failed, fall back to handoff", failure);
            metrics.event("appointment_flow_error", tenantId);
            return ReceptionDecision.handoff("APPOINTMENT_INTENT",
                "预约信息正在帮您整理，请稍候店员会协助您确认。",
                "APPOINTMENT_FLOW_ERROR", "预约流程编排失败",
                List.of("appointmentFlow", "createHandoffTask"));
        }
    }

    /**
     * 预约流程编排：把模型识别的预约意图交给编排器做多轮收集 + 草稿确认。
     * 编排器任何失败都回落转人工，不向客户暴露异常。
     */
    private ReceptionDecision appointmentFlow(String tenantId, Long conversationId,
                                              ReceptionIntentResult intent, ReceptionRunContext runContext) {
        if (conversationId == null) {
            return ReceptionDecision.handoff("APPOINTMENT_INTENT",
                "想预约的话，请先告诉我您的联系方式，我帮您登记。",
                "INTENT_NO_CONVERSATION", "缺少会话上下文，无法关联客户",
                List.of("intentClassifier", "createHandoffTask"));
        }
        try {
            // requestId 由 RunContext 提供（派生自 inboundMessageId），同一消息重放不会重复推进草稿
            AppointmentFlowOrchestrator.StepResult result = appointmentOrchestrator.orchestrate(
                tenantId, conversationId, intent, runContext == null ? null : runContext.requestId());
            return switch (result.step()) {
                case WAIT_CONFIRM -> ReceptionDecision.handoff("APPOINTMENT_CONFIRM", result.reply(),
                    "APPOINTMENT_NEEDS_STAFF_CONFIRMATION", "预约草稿待店员确认，尚未锁定时段",
                    List.of("intentClassifier", "appointmentFlow", "createHandoffTask"));
                case ASK_CUSTOMER, ASK_SERVICE, ASK_TIME ->
                    ReceptionDecision.reply("APPOINTMENT_ASK", result.reply(),
                        List.of("intentClassifier", "appointmentFlow"));
            };
        } catch (RuntimeException failure) {
            log.warn("Appointment flow orchestration failed, fall back to handoff", failure);
            metrics.event("appointment_flow_error", tenantId);
            return ReceptionDecision.handoff("APPOINTMENT_INTENT",
                "预约信息正在帮您整理，请稍候店员会协助您确认。",
                "APPOINTMENT_FLOW_ERROR", "预约流程编排失败",
                List.of("intentClassifier", "createHandoffTask"));
        }
    }

    private ReceptionDecision price(String tenantId, String question) {
        ReceptionToolResult result = toolRegistry.execute(ReceptionCapability.QUERY_PRICE,
            new ReceptionToolRequest(tenantId, question));
        if (result.empty()) {
            return ReceptionDecision.handoff("PRICE", "当前价目还在整理，我已经请店员为您确认。",
                "TOOL_EMPTY", "当前租户没有启用中的服务价目", List.of("queryPrice", "createHandoffTask"));
        }
        return ReceptionDecision.reply("PRICE", result.content(), List.of("queryPrice"), result.evidence());
    }

    private ReceptionDecision schedule(String tenantId) {
        ReceptionToolResult result = toolRegistry.execute(ReceptionCapability.QUERY_SCHEDULE,
            new ReceptionToolRequest(tenantId, ""));
        if (result.empty()) {
            return ReceptionDecision.handoff("SCHEDULE", "暂时没有查到可预约空档，我已经请店员帮您确认。",
                "TOOL_EMPTY", "未来没有可用预约时段", List.of("querySchedule", "createHandoffTask"));
        }
        return ReceptionDecision.reply("SCHEDULE", result.content(), List.of("querySchedule"));
    }

    private ReceptionDecision storeInfo(String tenantId, String question, String entryType, String label) {
        ReceptionToolResult result = toolRegistry.execute(ReceptionCapability.QUERY_STORE_INFO,
            new ReceptionToolRequest(tenantId, question, entryType));
        if (result.empty()) {
            return ReceptionDecision.handoff(entryType, label + "尚未配置，我已经请店员为您确认。",
                "TOOL_EMPTY", "当前租户没有启用中的" + label + "知识", List.of("queryStoreInfo", "createHandoffTask"));
        }
        return ReceptionDecision.reply(entryType, result.content(), List.of("queryStoreInfo"), result.evidence());
    }

    private ReceptionDecision orderProgress(String tenantId, String question, Long conversationId) {
        ReceptionToolResult result = toolRegistry.execute(ReceptionCapability.QUERY_ORDER,
            new ReceptionToolRequest(tenantId, question == null ? "" : question, "ORDER",
                conversationId, null, null, null, "", ""));
        if (result.empty()) {
            return ReceptionDecision.handoff("ORDER_PROGRESS", "我暂时没有查到该笔订单的进度，已经为您转接店员核查。",
                "TOOL_EMPTY", "未查询到订单记录", List.of("queryOrderProgress", "createHandoffTask"));
        }
        return ReceptionDecision.reply("ORDER_PROGRESS", result.content(), List.of("queryOrderProgress"),
            result.evidence());
    }

    private ReceptionDecision handProfile(String tenantId, String question, Long conversationId) {
        ReceptionToolResult result = toolRegistry.execute(ReceptionCapability.QUERY_HAND_PROFILE,
            new ReceptionToolRequest(tenantId, question == null ? "" : question, "HAND_PROFILE",
                conversationId, null, null, null, "", ""));
        if (result.empty()) {
            return ReceptionDecision.handoff("HAND_PROFILE", "我暂时没有查到您的手部测量档案，已经为您转接店员协助选码。",
                "TOOL_EMPTY", "未查询到手部尺码档案", List.of("queryHandProfile", "createHandoffTask"));
        }
        return ReceptionDecision.reply("HAND_PROFILE", result.content(), List.of("queryHandProfile"),
            result.evidence());
    }

    /**
     * 原 OPEN_QUESTION 路径（RAG 检索 + 模型生成）。完全保留阶段 A 之前的逻辑。
     * 阶段 B：传入 conversationId 让模型能看到多轮上下文。
     */
    private ReceptionDecision openQuestionFallback(String tenantId, String question, Long conversationId) {
        List<KnowledgeEvidence> evidence;
        ReceptionTraceRecorder.NodeHandle ragNode = traceBegin("rag-retrieve", "RAG_RETRIEVE",
            nodeSummary(question));
        try {
            evidence = toolRegistry.execute(ReceptionCapability.QUERY_KNOWLEDGE,
                new ReceptionToolRequest(tenantId, question)).evidence();
            traceRecorder.finishChildNode(ragNode, TraceConstants.STATUS_SUCCESS,
                "evidence=" + evidence.size());
        } catch (RuntimeException failure) {
            traceRecorder.finishChildNode(ragNode, TraceConstants.STATUS_ERROR,
                failure.getClass().getSimpleName());
            // RAG 被禁用或抛异常（rulesOnly=true 时 QUERY_KNOWLEDGE 会抛 RAG_DISABLED）→ 转人工
            return ReceptionDecision.handoff("OPEN_QUESTION", "这个问题我需要请店员确认，已经为您转接人工。",
                "RAG_DISABLED", "当前租户未启用 RAG 检索",
                List.of("searchKnowledge", "createHandoffTask"));
        }
        if (evidence.isEmpty()) {
            return ReceptionDecision.handoff("OPEN_QUESTION", "这个问题我需要请店员确认，已经为您转接人工。",
                "LOW_CONFIDENCE", "当前租户知识库没有足够证据",
                List.of("searchKnowledge", "createHandoffTask"));
        }
        try {
            ReceptionTraceRecorder.NodeHandle genNode = traceBegin("llm-generate", "LLM_GENERATE",
                nodeSummary(question));
            GeneratedReceptionAnswer answer;
            try {
                answer = answerGenerator.generate(tenantId, question, evidence, conversationId);
                traceRecorder.finishChildNode(genNode, TraceConstants.STATUS_SUCCESS,
                    "confidence=" + answer.confidence());
            } catch (RuntimeException generateFailure) {
                traceRecorder.finishChildNode(genNode, TraceConstants.STATUS_ERROR,
                    generateFailure.getClass().getSimpleName());
                throw generateFailure;
            }
            ReceptionTraceRecorder.NodeHandle validateNode = traceBegin("validate", "VALIDATE",
                nodeSummary(question));
            ReceptionOutputValidator.ValidationResult validation = outputValidator.validate(answer.content(), evidence);
            traceRecorder.finishChildNode(validateNode, TraceConstants.STATUS_SUCCESS,
                "accepted=" + validation.accepted());
            // 阶段 B：置信度已由模型/估算真实给出，不再硬编码。
            if (answer.confidence() < 0.65D || !validation.accepted()) {
                // 阶段 E：上报输出拒绝
                String reason = validation.accepted() ? "LOW_CONFIDENCE" : validation.failureCode();
                metrics.recordOutputRejected(tenantId, reason);
                return ReceptionDecision.handoff("OPEN_QUESTION", "这个问题我需要请店员确认，已经为您转接人工。",
                    "OUTPUT_REJECTED", validation.accepted() ? "模型回答置信度不足"
                        : "模型输出校验未通过：" + validation.failureCode(),
                    List.of("searchKnowledge", "validateOutput", "createHandoffTask"), evidence);
            }
            return new ReceptionDecision("OPEN_QUESTION", validation.content(), answer.confidence(), false,
                "", "", List.of("searchKnowledge", "generateAnswer", "validateOutput"), evidence);
        } catch (ReceptionModelUnavailableException failure) {
            return ReceptionDecision.handoff("OPEN_QUESTION", "智能接待暂时不可用，我已经为您转接人工处理。",
                failure.getFailureCode().name(), safeReason(failure),
                List.of("searchKnowledge", "createHandoffTask"), evidence);
        }
    }

    private static boolean containsAny(String value, List<String> keywords) {
        if (keywords == null || keywords.isEmpty()) {
            return false;
        }
        return keywords.stream().anyMatch(value::contains);
    }

    /** 分阶段 trace 开启（无活跃 trace 时 recorder 内部返回 null，链路上零开销）。 */
    private ReceptionTraceRecorder.NodeHandle traceBegin(String nodeName, String nodeType, String summary) {
        return traceRecorder.beginChildNode(nodeName, nodeType, ReceptionIntentRouter.class.getName(),
            "decide", summary);
    }

    private static String nodeSummary(String question) {
        return "questionSha256:" + ReceptionHashes.sha256(question == null ? "" : question).substring(0, 16);
    }

    private static String safeReason(ReceptionModelUnavailableException failure) {
        String type = failure == null ? "UNKNOWN" : failure.getFailureCode().name();
        return "模型调用失败（" + type + "）";
    }
}
