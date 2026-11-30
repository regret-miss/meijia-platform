package org.ruoyi.nail.reception.service;

public record ManualReplyDelivery(Long messageId, String tenantId, String channelCode,
                                  String externalUserId, String content, String requestId,
                                  String processedStatus, Long conversationId) {
}

