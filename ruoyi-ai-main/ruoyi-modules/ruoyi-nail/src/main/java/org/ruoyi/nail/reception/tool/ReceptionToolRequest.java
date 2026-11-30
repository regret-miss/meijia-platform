package org.ruoyi.nail.reception.tool;

public record ReceptionToolRequest(String tenantId, String question, String entryType,
                                   Long customerId, Long serviceVariantId, Long technicianId,
                                   Long slotId, String remark, String requestId) {
    public ReceptionToolRequest(String tenantId, String question) {
        this(tenantId, question, "", null, null, null, null, "", "");
    }

    public ReceptionToolRequest(String tenantId, String question, String entryType) {
        this(tenantId, question, entryType, null, null, null, null, "", "");
    }

    public static ReceptionToolRequest appointment(String tenantId, Long customerId, Long serviceVariantId,
                                                    Long technicianId, Long slotId, String remark,
                                                    String requestId) {
        return new ReceptionToolRequest(tenantId, "", "", customerId, serviceVariantId, technicianId,
            slotId, remark, requestId);
    }
}
