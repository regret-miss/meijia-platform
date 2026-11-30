package org.ruoyi.nail.notification.domain;

import lombok.Data;

import java.util.Date;

/** Per-channel delivery of one notification; retries and skips are recorded, never deleted. */
@Data
public class NailNotificationDelivery {
    private Long id;
    private String tenantId;
    private Long notificationId;
    private String channel;
    private String status;
    private Integer attemptCount;
    private String lastError;
    private Date sentTime;
    private Date createTime;
    private Date updateTime;
}
