package org.ruoyi.nail.reception.service;

/**
 * 预约会话槽位暂存：跨轮保存客户已提供但未凑齐成草稿的槽位。
 *
 * <p>生命周期：预约意图轮次中持续累积，草稿创建成功（槽位凑齐）时清除，
 * TTL 与预约草稿一致（appointment-draft-ttl）。
 */
public interface AppointmentSlotMemory {

    void save(String tenantId, Long conversationId, AppointmentSlotSnapshot snapshot);

    AppointmentSlotSnapshot load(String tenantId, Long conversationId);

    void clear(String tenantId, Long conversationId);
}
