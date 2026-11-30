package org.ruoyi.nail.reception.channel;

public record ChannelOutboundMessage(Long messageId, String tenantId, String externalUserId,
                                     String messageType, String content, String idempotencyKey) {
}

