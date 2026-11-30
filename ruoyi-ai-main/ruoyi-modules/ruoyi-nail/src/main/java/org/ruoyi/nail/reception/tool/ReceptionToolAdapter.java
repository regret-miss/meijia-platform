package org.ruoyi.nail.reception.tool;

import dev.langchain4j.agent.tool.Tool;
import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.reception.policy.ReceptionPolicyEngine;
import org.ruoyi.nail.reception.service.HandoffTaskService;
import org.ruoyi.nail.reception.service.ReceptionHashes;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * {@link ReceptionTools} 的实现：桥接到既有 {@link ReceptionTool} + 转人工服务。
 *
 * <p>不引入新查询逻辑，全部委托给已有组件。租户从 {@link ReceptionTenantContext}（ThreadLocal）读取，
 * 每次调用前先过 {@link ReceptionPolicyEngine} 门禁，模型无法绕过 policy、也无法伪造租户。</p>
 *
 * <p>{@code @Tool} 必须写在本类（具体类）上：Java 注解不从接口继承，
 * AiServices 只扫描传入对象的具体类方法。</p>
 */
@Component
@RequiredArgsConstructor
public class ReceptionToolAdapter implements ReceptionTools {

    private static final Set<String> STORE_INFO_TYPES = Set.of("ADDRESS", "BUSINESS_HOURS");

    private final ReceptionToolRegistry toolRegistry;
    private final HandoffTaskService handoffTaskService;
    private final ReceptionPolicyEngine policyEngine;

    @Override
    @Tool("查询门店当前启用的服务与穿戴甲商品价目概览。")
    public String queryPrice(String customerQuestion) {
        String tenantId = requireTenant("查询价格");
        policyEngine.requireCapability(ReceptionCapability.QUERY_PRICE, tenantId);
        ReceptionToolResult result = toolRegistry.execute(ReceptionCapability.QUERY_PRICE,
            new ReceptionToolRequest(tenantId, customerQuestion == null ? "" : customerQuestion));
        if (result.empty()) {
            return "（当前租户没有可用价目，请让客户询问具体服务或穿戴甲款式名。）";
        }
        ReceptionTenantContext.recordToolOutput(result.content());
        return result.content();
    }

    @Override
    @Tool("查询门店未来可预约时段概览。")
    public String querySchedule() {
        String tenantId = requireTenant("查询档期");
        policyEngine.requireCapability(ReceptionCapability.QUERY_SCHEDULE, tenantId);
        ReceptionToolResult result = toolRegistry.execute(ReceptionCapability.QUERY_SCHEDULE,
            new ReceptionToolRequest(tenantId, ""));
        if (result.empty()) {
            return "（未来没有可用预约时段，建议转人工。）";
        }
        ReceptionTenantContext.recordToolOutput(result.content());
        return result.content();
    }

    @Override
    @Tool("查询门店信息。entryType 只能是 ADDRESS（地址）或 BUSINESS_HOURS（营业时间）。")
    public String queryStoreInfo(String entryType, String customerQuestion) {
        String tenantId = requireTenant("查询门店信息");
        // 白名单校验：entryType 只允许 ADDRESS / BUSINESS_HOURS，防止模型传非法值触发意外查询
        String normalizedType = entryType == null ? "" : entryType.trim().toUpperCase(Locale.ROOT);
        if (!STORE_INFO_TYPES.contains(normalizedType)) {
            return "查询类型无效，只支持 ADDRESS 或 BUSINESS_HOURS。";
        }
        policyEngine.requireCapability(ReceptionCapability.QUERY_STORE_INFO, tenantId);
        ReceptionToolResult result = toolRegistry.execute(ReceptionCapability.QUERY_STORE_INFO,
            new ReceptionToolRequest(tenantId, customerQuestion == null ? "" : customerQuestion, normalizedType));
        if (result.empty()) {
            return "（未配置该类门店信息，建议转人工。）";
        }
        ReceptionTenantContext.recordToolOutput(result.content());
        return result.content();
    }

    @Override
    @Tool("在门店知识库检索与客户问题最相关的资料。")
    public String searchKnowledge(String customerQuestion) {
        String tenantId = requireTenant("检索知识库");
        policyEngine.requireCapability(ReceptionCapability.QUERY_KNOWLEDGE, tenantId);
        ReceptionToolResult result = toolRegistry.execute(ReceptionCapability.QUERY_KNOWLEDGE,
            new ReceptionToolRequest(tenantId, customerQuestion == null ? "" : customerQuestion));
        if (result.empty()) {
            return "（知识库中没有找到相关证据，建议转人工。）";
        }
        List<org.ruoyi.nail.reception.rag.KnowledgeEvidence> ev = result.evidence();
        StringBuilder sb = new StringBuilder();
        sb.append("找到 ").append(ev.size()).append(" 条相关资料：\n");
        for (int i = 0; i < ev.size(); i++) {
            org.ruoyi.nail.reception.rag.KnowledgeEvidence e = ev.get(i);
            sb.append("[").append(i + 1).append("] ")
              .append(e.title()).append("（").append(e.entryType()).append("）\n")
              .append(e.content()).append("\n\n");
        }
        String formatted = sb.toString();
        ReceptionTenantContext.recordToolOutput(formatted);
        return formatted;
    }

    @Override
    @Tool("查询当前客户的订单状态、定制穿戴甲手工制作轮次、质检结果及物流运单轨迹。")
    public String queryOrderProgress(String customerQuestion) {
        String tenantId = requireTenant("查询订单进度");
        policyEngine.requireCapability(ReceptionCapability.QUERY_ORDER, tenantId);
        ReceptionToolResult result = toolRegistry.execute(ReceptionCapability.QUERY_ORDER,
            new ReceptionToolRequest(tenantId, customerQuestion == null ? "" : customerQuestion,
                "ORDER", ReceptionTenantContext.currentConversationId(), null, null, null, "", ""));
        if (result.empty()) {
            return "（暂未查询到订单记录，请客户核对订单号或转人工。）";
        }
        ReceptionTenantContext.recordToolOutput(result.content());
        return result.content();
    }

    @Override
    @Tool("查询当前消费者的手部测量档案、十指宽度与推荐穿戴甲尺码（XS/S/M/L）。")
    public String queryHandProfile(String customerQuestion) {
        String tenantId = requireTenant("查询手部尺码档案");
        policyEngine.requireCapability(ReceptionCapability.QUERY_HAND_PROFILE, tenantId);
        ReceptionToolResult result = toolRegistry.execute(ReceptionCapability.QUERY_HAND_PROFILE,
            new ReceptionToolRequest(tenantId, customerQuestion == null ? "" : customerQuestion,
                "HAND_PROFILE", ReceptionTenantContext.currentConversationId(), null, null, null, "", ""));
        if (result.empty()) {
            return "（暂未查询到手部尺码档案，请引导客户在小程序完成 1 分钟手寸测量。）";
        }
        ReceptionTenantContext.recordToolOutput(result.content());
        return result.content();
    }

    @Override
    @Tool("把当前会话转交店员人工处理。reason 说明转人工原因。")
    public String createHandoffTask(String reason) {
        String tenantId = requireTenant("转人工");
        policyEngine.requireCapability(ReceptionCapability.CREATE_HANDOFF, tenantId);
        String normalizedReason = (reason == null || reason.isBlank()) ? "AI 主动转人工" : reason.trim();
        ReceptionTenantContext.recordHandoff(normalizedReason);
        Long conversationId = ReceptionTenantContext.currentConversationId();
        if (conversationId != null) {
            // 在完整会话上下文中，由 ReceptionAgentExecutor 返回 handoff=true 交由
            // ReceptionProcessingService 统一创建带 conversationId/customerId/sourceMessageId 的完整工单，
            // 并将对话切换为 HANDOFF 态，避免产生孤儿工单。
            return "已为您登记转接人工店员处理，请稍候。";
        }
        Long taskId = handoffTaskService.createSimpleHandoff(tenantId,
            normalizedReason,
            ReceptionHashes.stableRequestId("agent", tenantId, String.valueOf(System.nanoTime())));
        return "已为您转接店员处理（任务号 " + taskId + "），请稍候。";
    }

    @Override
    @Tool("需要向客户追问更多细节时调用。")
    public String requestClarification(String customerQuestion) {
        return "请向客户追问更多细节，例如客户是想了解哪一项服务、哪个时间、哪位技师。";
    }

    private String requireTenant(String action) {
        String tenantId = ReceptionTenantContext.currentTenant();
        if (tenantId == null || tenantId.isBlank()) {
            // 租户上下文缺失属于集成错误，抛异常让 langchain4j 作为工具错误反馈给模型
            throw new IllegalStateException("缺少租户上下文，无法" + action);
        }
        return tenantId;
    }
}
