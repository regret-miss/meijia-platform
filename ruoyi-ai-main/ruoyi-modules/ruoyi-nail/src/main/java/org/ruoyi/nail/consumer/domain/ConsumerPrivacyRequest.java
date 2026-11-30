package org.ruoyi.nail.consumer.domain;

import lombok.Getter;
import lombok.Setter;
import java.time.LocalDateTime;

@Getter
@Setter
public class ConsumerPrivacyRequest {
    private Long id;
    private Long consumerId;
    private String tenantId;
    private String requestType;
    private String status;
    private String reasonCipher;
    private String receiptHash;
    private String receiptCipher;
    private LocalDateTime receiptExpires;
    private String resultCipher;
    private String resultHash;
    private LocalDateTime resultExpires;
    private String outcome;
    private Integer attempts;
    private Integer version;
    private LocalDateTime nextAttempt;
    private LocalDateTime createTime;
    private LocalDateTime completedTime;
}
