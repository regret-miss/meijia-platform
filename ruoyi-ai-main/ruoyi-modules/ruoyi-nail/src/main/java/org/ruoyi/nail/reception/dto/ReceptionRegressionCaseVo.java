package org.ruoyi.nail.reception.dto;

import lombok.Builder;

import java.util.Date;

@Builder
public record ReceptionRegressionCaseVo(Long id, Long sourceFeedbackId, String caseKey,
                                        String questionMasked, String expectedReplyMasked,
                                        String expectedRoute, String knowledgeEvidenceJson,
                                        String rootCause, String status, Long approvedBy,
                                        Date approvedTime, Date createTime) {
}
