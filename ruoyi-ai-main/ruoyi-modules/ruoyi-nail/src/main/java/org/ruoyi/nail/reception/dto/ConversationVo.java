package org.ruoyi.nail.reception.dto;

import lombok.Builder;

import java.util.Date;

@Builder
public record ConversationVo(Long id, Long channelUserId, String externalUserId, String nickname,
                             String channelCode, String status,
                             Date lastMessageTime, Date lastResponseTime, Integer unresolvedCount,
                             Long handoffTaskId, Date createTime, Date updateTime) {
}
