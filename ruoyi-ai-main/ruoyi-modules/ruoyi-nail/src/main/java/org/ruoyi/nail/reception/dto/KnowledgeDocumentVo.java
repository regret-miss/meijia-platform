package org.ruoyi.nail.reception.dto;

import lombok.Builder;

import java.util.Date;

@Builder
public record KnowledgeDocumentVo(Long id, String fileName, String mimeType, Long fileSize,
                                  String entryType, String tagsJson, Integer chunkCount,
                                  Integer characterCount, String status, String failureReason,
                                  Integer version, Long ownerId, Long reviewerId,
                                  Date submittedTime, Date approvedTime, Date effectiveTime,
                                  Date expiresTime, String revokeReason,
                                  Date createTime, Date updateTime) {
}
