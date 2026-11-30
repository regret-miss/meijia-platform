package org.ruoyi.nail.reception.service;

/**
 * 预约会话槽位快照：跨轮暂存客户已提供、但尚未凑齐成草稿的槽位文本。
 *
 * <p>合并语义：{@code incoming} 中非空的字段覆盖 {@code base}，空字段沿用 {@code base}——
 * 客户最新说法优先，历史说法兜底。technician/partySize 为体验增强字段，
 * 旧 Redis 快照反序列化时缺失即为 null，按未提供处理，天然向后兼容。</p>
 */
public record AppointmentSlotSnapshot(String serviceType, String timePreference,
                                      String technician, Integer partySize) {

    public AppointmentSlotSnapshot(String serviceType, String timePreference) {
        this(serviceType, timePreference, null, null);
    }

    public boolean isEmpty() {
        return isBlank(serviceType) && isBlank(timePreference)
            && isBlank(technician) && partySize == null;
    }

    public static AppointmentSlotSnapshot merge(AppointmentSlotSnapshot base, AppointmentSlotSnapshot incoming) {
        if (base == null) {
            return incoming;
        }
        if (incoming == null) {
            return base;
        }
        return new AppointmentSlotSnapshot(
            isBlank(incoming.serviceType()) ? base.serviceType() : incoming.serviceType(),
            isBlank(incoming.timePreference()) ? base.timePreference() : incoming.timePreference(),
            isBlank(incoming.technician()) ? base.technician() : incoming.technician(),
            incoming.partySize() == null ? base.partySize() : incoming.partySize());
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
