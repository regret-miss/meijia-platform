package org.ruoyi.nail.notification.domain;

import lombok.Data;

import java.util.Date;

/** Transactional outbox row; written in the same transaction as the business state change. */
@Data
public class NailOutboxEvent {
    private Long id;
    private String tenantId;
    private String eventType;
    private String bizKey;
    private String payload;
    private String status;
    private Integer attemptCount;
    private Integer maxAttempts;
    private Date nextAttemptTime;
    private Date dispatchedTime;
    private String lastError;
    private Date createTime;
    private Date updateTime;
}
