package org.ruoyi.nail.consumer.domain;

import lombok.Getter;
import lombok.Setter;
import java.time.LocalDateTime;

/** Append-only evidence. Privacy fields must be mapped to a response DTO rather than serialized. */
@Getter
@Setter
public class ConsumerConsent {
    private Long id;
    private Long consumerId;
    private String tenantId;
    private AgreementType agreementType;
    private Long agreementId;
    private String decision;
    private String requestId;
    private String requestHash;
    private String channel;
    private String networkCipher;
    private String userAgent;
    private LocalDateTime createTime;
}
