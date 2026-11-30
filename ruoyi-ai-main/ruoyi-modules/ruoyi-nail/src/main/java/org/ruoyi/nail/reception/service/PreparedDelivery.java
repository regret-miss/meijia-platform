package org.ruoyi.nail.reception.service;

public record PreparedDelivery(Long outboundMessageId, String tenantId, String channelCode,
                               String externalUserId, String messageType, String content,
                               String idempotencyKey, Long conversationId, boolean alreadySent,
                               String sentExternalMessageId, boolean suppressed) {
    public static PreparedDelivery suppressed(String tenantId, Long conversationId) {
        return new PreparedDelivery(null, tenantId, "", "", "", "", "", conversationId,
            false, "", true);
    }
}
