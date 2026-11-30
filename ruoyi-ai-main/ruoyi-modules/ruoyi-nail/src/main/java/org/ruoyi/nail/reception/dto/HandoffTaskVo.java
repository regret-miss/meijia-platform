package org.ruoyi.nail.reception.dto;

import lombok.Builder;

import java.util.Date;

@Builder
public record HandoffTaskVo(Long id, Long conversationId, Long customerId, Long sourceMessageId,
                            String triggerType, String reason, String summaryJson,
                            String recentMessagesJson, String toolsJson, String status, Long assigneeId,
                            Date firstResponseDeadline, Date assignedTime, Integer escalationLevel,
                            Date escalatedTime,
                            Long resolvedBy, Date resolvedTime, String resolutionNote,
                            String closeReason,
                            Date createTime, Date updateTime) {
}
