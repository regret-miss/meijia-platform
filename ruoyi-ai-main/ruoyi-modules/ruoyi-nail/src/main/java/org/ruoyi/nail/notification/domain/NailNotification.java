package org.ruoyi.nail.notification.domain;

import lombok.Data;

import java.util.Date;

/** In-app notification, the user-visible fact of every delivery. */
@Data
public class NailNotification {
    private Long id;
    private String tenantId;
    private Long consumerId;
    private String templateCode;
    private String title;
    private String body;
    private String bizType;
    private Long bizId;
    private Integer readFlag;
    private Date readTime;
    private Date createTime;
}
