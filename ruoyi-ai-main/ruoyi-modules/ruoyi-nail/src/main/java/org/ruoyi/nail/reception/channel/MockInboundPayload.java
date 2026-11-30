package org.ruoyi.nail.reception.channel;

public record MockInboundPayload(String externalMessageId, String externalUserId, String nickname,
                                 String messageType, String content, Long receivedEpochMillis) {
}

