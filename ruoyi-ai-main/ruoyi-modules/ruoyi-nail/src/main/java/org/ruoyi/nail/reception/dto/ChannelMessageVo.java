package org.ruoyi.nail.reception.dto;

import lombok.Builder;

import java.util.Date;

@Builder
public record ChannelMessageVo(Long id, Long conversationId, Long replyToMessageId, String direction,
                               String messageType, String content, String processedStatus, Date receivedTime,
                               Date sentTime, String failureReason, Date createTime, String evidenceSummary) {
}

