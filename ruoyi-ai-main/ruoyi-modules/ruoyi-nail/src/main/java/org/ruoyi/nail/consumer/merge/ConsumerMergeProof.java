package org.ruoyi.nail.consumer.merge;

import lombok.Data;
import java.time.LocalDateTime;

@Data
public class ConsumerMergeProof {
    private Long id;
    private Long requesterId;
    private Long verifiedConsumerId;
    private long requesterEpoch;
    private long verifiedEpoch;
    private String tenantId;
    private String siteKey;
    private String proofHash;
    private String tokenCipher;
    private String method;
    private LocalDateTime expiresAt;
    private Long consumedBy;
    @Override public String toString() { return "ConsumerMergeProof[id=" + id + "]"; }
}
