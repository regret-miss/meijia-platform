package org.ruoyi.nail.touch.gateway;

public record TouchDeliveryCommand(Long taskId, String tenantId, String idempotencyKey,
                                   Long customerId, String channelCode, String taskType,
                                   String payloadJson) {
}

