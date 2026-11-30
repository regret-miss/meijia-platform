package org.ruoyi.nail.consumer.domain;

import lombok.Data;

/** Idempotency receipt only; no domain payload or sensitive plaintext is retained here. */
@Data
public class ConsumerMutation {
    private Long consumerId;
    private String requestId;
    private String operation;
    private String requestHash;
    private String resourceId;
    private Integer resultVersion;
}
