package org.ruoyi.nail.reception.channel;

import java.util.Date;

public record ChannelMessage(String externalMessageId, String externalUserId, String nickname,
                             String messageType, String content, String rawPayload, Date receivedTime) {
}

