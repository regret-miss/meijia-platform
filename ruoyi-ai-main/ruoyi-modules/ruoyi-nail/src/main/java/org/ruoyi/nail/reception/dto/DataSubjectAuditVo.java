package org.ruoyi.nail.reception.dto;

import lombok.Builder;

import java.util.Date;

@Builder
public record DataSubjectAuditVo(Long id, String requestId, Long channelUserId, String requestType,
                                 String status, String subjectHash, String reason,
                                 String resourceCountsJson, String evidenceHash, Long requestedBy,
                                 Date completedTime, Date expiresTime, Date createTime) {
}
