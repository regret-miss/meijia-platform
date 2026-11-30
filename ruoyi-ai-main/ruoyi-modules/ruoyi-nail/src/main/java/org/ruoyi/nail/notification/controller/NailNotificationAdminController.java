package org.ruoyi.nail.notification.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.notification.domain.NailNotification;
import org.ruoyi.nail.notification.domain.NailNotificationDelivery;
import org.ruoyi.nail.notification.service.NotificationAuditService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 运营侧通知审计：站内通知记录与逐通道投递结果（"用户说没收到"时的定位入口）。
 *
 * <p>权限复用 {@code nail:outbox-event:list}：投递记录与 outbox 异常队列是同一块运营面上的
 * 只读数据，按通知域再拆一个权限只会增加角色配置成本，不增加安全边界。
 */
@RestController
@RequestMapping("/nail/notifications")
@RequiredArgsConstructor
public class NailNotificationAdminController {

    private final NotificationAuditService audit;

    @GetMapping
    @SaCheckPermission("nail:outbox-event:list")
    public TableDataInfo<NailNotification> list(
        @RequestParam(required = false) Long consumerId,
        @RequestParam(required = false) String bizType,
        PageQuery pageQuery) {
        return audit.listNotifications(TenantHelper.getTenantId(), consumerId, bizType, pageQuery);
    }

    @GetMapping("/deliveries")
    @SaCheckPermission("nail:outbox-event:list")
    public TableDataInfo<NailNotificationDelivery> deliveries(
        @RequestParam(required = false) String channel,
        @RequestParam(required = false) String status,
        @RequestParam(required = false) Long notificationId,
        PageQuery pageQuery) {
        return audit.listDeliveries(TenantHelper.getTenantId(), channel, status, notificationId, pageQuery);
    }
}