package org.ruoyi.nail.reception.ai;

/**
 * 意图分类枚举。
 *
 * 设计要点：
 * - 与 {@link org.ruoyi.nail.reception.service.ReceptionIntentRouter} 内的关键词快速通道语义一一对应
 * - SENSITIVE 是最高优先级，永远不走模型（关键词先于一切）
 * - APPOINTMENT_INTENT 表示用户有预约意图但槽位可能不完整，进入预约流程
 * - UNKNOWN 表示模型无法判断，应回落原 OPEN_QUESTION 路径
 */
public enum ReceptionIntentCategory {
    SENSITIVE,
    PRICE,
    SCHEDULE,
    ADDRESS,
    BUSINESS_HOURS,
    ORDER_PROGRESS,
    APPOINTMENT_INTENT,
    KNOWLEDGE,
    CHITCHAT,
    UNKNOWN
}