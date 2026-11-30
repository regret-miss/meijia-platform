package org.ruoyi.nail.notification.domain;

import lombok.Data;

import java.util.Date;

/**
 * 租户级通知文案（V065）。{@code templateCode} 与 outbox 的 {@code event_type} 同名，
 * 派发时启用模板优先，缺行或停用回退 {@code NotificationDispatcher} 的代码常量。
 * {@code version} 是内容修订号（每次修改 +1），用于确认线上文案版本，不参与匹配。
 */
@Data
public class NailNotificationTemplate {
    private Long id;
    private String tenantId;
    private String templateCode;
    private String bizType;
    private String title;
    private String body;
    private Integer version;
    private Integer enabled;
    private String remark;
    private Long createBy;
    private Long updateBy;
    private Date createTime;
    private Date updateTime;
}