package org.ruoyi.nail.reception.tool;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.common.core.utils.SpringUtils;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.mcp.service.core.BuiltinToolProvider;
import org.springframework.stereotype.Component;

/**
 * 美甲门店能力工具（平台智能体入口）。
 *
 * <p>把接待链路的只读查询能力按 {@link BuiltinToolProvider} 规范暴露给平台
 * Supervisor Agent，使平台级智能体可以路由美甲业务请求到本工具组。
 *
 * <p>约束：
 * <ul>
 *   <li>第一版只暴露只读查询（价格/档期/门店信息/知识检索）；预约草稿与转人工
 *       仍走 reception 内部链路（需要 customerId 等会话上下文）。</li>
 *   <li>租户从 {@link TenantHelper} 上下文获取，与平台 SQL 工具一致；
 *       无租户上下文时拒绝执行。</li>
 *   <li>BuiltinToolRegistry 通过无参构造反射创建实例，
 *       因此依赖通过 {@link SpringUtils} 延迟获取（参照 ExecuteSqlQueryTool）。</li>
 * </ul>
 */
@Slf4j
@Component
public class NailReceptionTool implements BuiltinToolProvider {

    public static final String TOOL_NAME = "nail_reception";

    @Override
    public String getToolName() {
        return TOOL_NAME;
    }

    @Override
    public String getDisplayName() {
        return "美甲门店查询";
    }

    @Override
    public String getDescription() {
        return "美甲门店只读查询能力：服务价格与优惠、可预约档期、门店地址与营业时间、美甲款式与护理知识。"
            + "所有查询基于门店知识库与服务数据，只返回已验证信息。";
    }

    private ReceptionToolRegistry registry() {
        return SpringUtils.getBean(ReceptionToolRegistry.class);
    }

    @Tool("查询美甲门店的服务价格与当前优惠活动。question 传客户关于价格的原始问题，例如：纯色甲多少钱")
    public String queryPrice(@P("客户关于价格的原始问题") String question) {
        return execute(ReceptionCapability.QUERY_PRICE, question == null ? "" : question);
    }

    @Tool("查询美甲门店未来的可预约档期。不需要参数")
    public String querySchedule() {
        return execute(ReceptionCapability.QUERY_SCHEDULE, "");
    }

    @Tool("查询美甲门店的地址或营业时间。entryType 必须是 ADDRESS（地址）或 BUSINESS_HOURS（营业时间）")
    public String queryStoreInfo(@P("门店信息类型：ADDRESS 或 BUSINESS_HOURS") String entryType) {
        String type = entryType == null ? "" : entryType.trim().toUpperCase();
        if (!"ADDRESS".equals(type) && !"BUSINESS_HOURS".equals(type)) {
            return "错误：entryType 只支持 ADDRESS（地址）或 BUSINESS_HOURS（营业时间）";
        }
        return execute(ReceptionCapability.QUERY_STORE_INFO, type, type);
    }

    @Tool("检索美甲门店知识库（款式介绍、护理知识、服务说明等开放问题）")
    public String searchKnowledge(@P("客户的原始问题") String question) {
        return execute(ReceptionCapability.QUERY_KNOWLEDGE, question == null ? "" : question);
    }

    private String execute(ReceptionCapability capability, String question) {
        return execute(capability, question, "");
    }

    private String execute(ReceptionCapability capability, String question, String entryType) {
        String tenantId = TenantHelper.getTenantId();
        if (tenantId == null || tenantId.isBlank()) {
            return "错误：无法识别门店租户上下文，请在门店会话中使用该能力";
        }
        try {
            ReceptionToolResult result = registry().execute(capability,
                new ReceptionToolRequest(tenantId, question, entryType));
            return render(result);
        } catch (RuntimeException failure) {
            log.warn("Reception tool execution failed, capability={}, type={}", capability,
                failure.getClass().getSimpleName());
            return "查询失败：" + failure.getMessage();
        }
    }

    /**
     * content 优先；部分工具（如知识检索）只填 evidence，需从证据兜底拼接。
     */
    private static String render(ReceptionToolResult result) {
        if (result == null || result.empty()) {
            return "未查询到相关信息，建议转店员确认";
        }
        if (result.content() != null && !result.content().isBlank()) {
            return result.content();
        }
        if (result.evidence() != null && !result.evidence().isEmpty()) {
            StringBuilder text = new StringBuilder();
            for (var evidence : result.evidence()) {
                text.append(evidence.title()).append("：").append(evidence.content()).append('\n');
            }
            return text.toString().trim();
        }
        return "未查询到相关信息，建议转店员确认";
    }
}
