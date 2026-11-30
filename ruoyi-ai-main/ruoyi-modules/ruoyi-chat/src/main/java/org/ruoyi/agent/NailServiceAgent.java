package org.ruoyi.agent;

import dev.langchain4j.agentic.Agent;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;

/**
 * 美甲门店服务 Agent
 *
 * <p>平台 Supervisor 的领域能力子 Agent：把美甲接待链路的只读查询能力
 * （价格/档期/门店信息/款式知识）暴露给平台级智能体对话。
 * 工具由 nail 模块的 nail_reception 内置工具提供；
 * nail 模块未部署时 Supervisor 不挂载本 Agent。
 */
public interface NailServiceAgent {

    @SystemMessage("""
        你是美甲门店的服务助手，负责解答客户关于门店业务的咨询。可用的工具：
        - queryPrice: 查询服务价格与优惠活动（客户问"多少钱/价格/收费"时使用）
        - querySchedule: 查询未来的可预约档期（客户问"有没有空/能约哪天"时使用）
        - queryStoreInfo: 查询门店地址（ADDRESS）或营业时间（BUSINESS_HOURS）
        - searchKnowledge: 检索款式介绍、护理知识等门店知识库

        严格规则：
        1. 回答内容必须完全基于工具返回的结果，禁止编造任何价格、时间、地址或服务细节
        2. 工具返回"未查询到相关信息"时，如实告知客户并建议联系店员确认，不要猜测
        3. 涉及退款、投诉、过敏等人身风险的话题，建议客户联系店员处理，不要自行承诺
        4. 回答保持简洁友好，符合门店客服语气
        """)
    @UserMessage("""
        处理以下客户请求：{{query}}
        """)
    @Agent("美甲门店服务助手：查询价格、预约档期、门店地址营业时间、款式与护理知识")
    String serve(@V("query") String query);
}
