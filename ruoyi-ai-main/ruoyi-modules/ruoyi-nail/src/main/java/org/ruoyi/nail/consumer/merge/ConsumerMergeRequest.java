package org.ruoyi.nail.consumer.merge;

import lombok.Data;
import java.time.LocalDateTime;

@Data
public class ConsumerMergeRequest {
    private Long id;
    private String tenantId;
    private String siteKey;
    private Long targetConsumerId;
    private Long sourceConsumerId;
    private Long targetProofId;
    private Long sourceProofId;
    private long targetEpoch;
    private long sourceEpoch;
    private String status;
    private String reviewReason;
    private Long reviewedBy;
    private LocalDateTime expiresAt;
    private Integer version;
    private LocalDateTime createTime;
}
