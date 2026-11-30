package org.ruoyi.nail.reception.tool;

/**
 * 接待 Agent 的工具方法集合（阶段 C）。
 *
 * <p>与 {@link ReceptionToolAgent} 分离：本接口只含工具方法，
 * 由 {@link ReceptionToolAdapter} 实现；{@link ReceptionToolAgent} 在此基础上加
 * {@code chat} 主入口，供 AiServices 动态代理。分离后适配器无需实现 chat。</p>
 *
 * <p>注意：{@code @Tool} 描述必须写在 {@link ReceptionToolAdapter} 的实现方法上——
 * Java 注解不从接口继承，langchain4j AiServices 只扫描传入对象的具体类方法。</p>
 *
 * <p>工具方法不接收 tenantId——租户从 {@link ReceptionTenantContext}（ThreadLocal）读取，
 * 模型无法伪造租户。</p>
 *
 * <p><strong>写工具策略</strong>：暴露给模型的工具中，除 {@link #createHandoffTask}（转人工工单）
 * 外全部为只读查询。转人工是唯一允许模型触发的写操作，且必须经过
 * {@code ReceptionPolicyEngine} 的 capability 门禁与人工工单审计；
 * 价格/预约/订单等业务写入绝不暴露给模型（预约草稿由预约编排器走结构化流程）。</p>
 */
public interface ReceptionTools {

    String queryPrice(String customerQuestion);

    String querySchedule();

    String queryStoreInfo(String entryType, String customerQuestion);

    String searchKnowledge(String customerQuestion);

    String queryOrderProgress(String customerQuestion);

    String queryHandProfile(String customerQuestion);

    String createHandoffTask(String reason);

    String requestClarification(String customerQuestion);
}
