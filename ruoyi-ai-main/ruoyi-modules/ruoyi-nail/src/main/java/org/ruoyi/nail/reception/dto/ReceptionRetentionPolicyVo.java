package org.ruoyi.nail.reception.dto;

import lombok.Builder;

@Builder
public record ReceptionRetentionPolicyVo(String rawPayloadRetention, String messageContentRetention,
                                         String handoffContentRetention, String runAuditRetention,
                                         String feedbackContentRetention,
                                         String exportSnapshotRetention,
                                         String complianceSummaryRetention) {
}
