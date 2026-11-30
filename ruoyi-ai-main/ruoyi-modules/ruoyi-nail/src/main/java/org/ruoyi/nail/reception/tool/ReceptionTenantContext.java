package org.ruoyi.nail.reception.tool;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 接待 Agent 租户上下文（阶段 C）。
 *
 * <p>工具方法由 langchain4j 反射调用，无法通过 Spring 注入获取租户。因此用 ThreadLocal
 * 在 Agent 会话边界设置/清理租户，工具内部读取，<strong>避免模型伪造 tenantId</strong>。</p>
 *
 * <p>同时在单次 Agent 调用内记录工具返回证据与转人工意图，供 {@code ReceptionAgentExecutor}
 * 构造完整决策（带真实证据校验 + 完整会话/客户/消息关联的转人工工单）。</p>
 */
public final class ReceptionTenantContext {

    private static final ThreadLocal<String> TENANT = new ThreadLocal<>();
    private static final ThreadLocal<Long> CONVERSATION_ID = new ThreadLocal<>();
    private static final ThreadLocal<String> HANDOFF_REASON = new ThreadLocal<>();
    private static final ThreadLocal<List<String>> TOOL_OUTPUTS = new ThreadLocal<>();

    private ReceptionTenantContext() {
    }

    public static void set(String tenantId) {
        set(tenantId, null);
    }

    public static void set(String tenantId, Long conversationId) {
        TENANT.set(tenantId);
        CONVERSATION_ID.set(conversationId);
        HANDOFF_REASON.remove();
        TOOL_OUTPUTS.set(new ArrayList<>());
    }

    public static String currentTenant() {
        return TENANT.get();
    }

    public static Long currentConversationId() {
        return CONVERSATION_ID.get();
    }

    public static void recordHandoff(String reason) {
        HANDOFF_REASON.set(reason == null || reason.isBlank() ? "AI 主动转人工" : reason.trim());
    }

    public static String handoffReason() {
        return HANDOFF_REASON.get();
    }

    public static void recordToolOutput(String output) {
        if (output == null || output.isBlank()) {
            return;
        }
        List<String> list = TOOL_OUTPUTS.get();
        if (list == null) {
            list = new ArrayList<>();
            TOOL_OUTPUTS.set(list);
        }
        list.add(output);
    }

    public static List<String> toolOutputs() {
        List<String> list = TOOL_OUTPUTS.get();
        return list == null ? Collections.emptyList() : List.copyOf(list);
    }

    public static void clear() {
        TENANT.remove();
        CONVERSATION_ID.remove();
        HANDOFF_REASON.remove();
        TOOL_OUTPUTS.remove();
    }
}