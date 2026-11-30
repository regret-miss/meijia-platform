package org.ruoyi.nail.reception.dto;

import lombok.Builder;

import java.util.Date;

@Builder
public record KnowledgeEntryVo(Long id, String title, String entryType, String content, String tagsJson,
                               Long documentId, Integer chunkIndex, Integer chunkCount, String sourceName,
                               String vectorStatus, String embeddingModel, Integer embeddingDimension,
                               Integer indexedVersion, Date indexedTime, Integer version, String status,
                               Long ownerId, Long reviewerId, Date submittedTime, Date approvedTime,
                               Date effectiveTime, Date expiresTime, String revokeReason,
                               Date createTime, Date updateTime) {
}
