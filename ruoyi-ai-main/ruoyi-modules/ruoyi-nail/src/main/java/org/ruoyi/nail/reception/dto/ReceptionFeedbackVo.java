package org.ruoyi.nail.reception.dto;

import lombok.Builder;

import java.util.Date;

@Builder
public record ReceptionFeedbackVo(Long id, Long runId, Long inboundMessageId, Long outboundMessageId,
                                  String questionMasked, String originalReplyMasked,
                                  String correctedReplyMasked, String reasonCategory, String rootCause,
                                  String resolutionAction, String route, String policyResult,
                                  String knowledgeEvidenceJson, String status, String resolutionNote,
                                  Long regressionCaseId, Long operatorId, Long reviewedBy,
                                  Date reviewedTime, Date expiresTime, Date createTime, Date updateTime) {
}
