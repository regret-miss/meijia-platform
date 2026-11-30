package org.ruoyi.nail.notification.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.notification.domain.NailNotification;
import org.ruoyi.nail.notification.domain.NailNotificationDelivery;
import org.ruoyi.nail.notification.mapper.NailNotificationMapper;
import org.ruoyi.nail.shared.NailPageQueries;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 运营侧通知审计（只读）：站内通知记录与逐通道投递结果。
 *
 * <p>与消费者侧的 {@link NotificationQueryService} 分开：那个服务强制以"当前登录消费者"为
 * 过滤条件，这里的调用方是运营，可以按消费者/业务类型/渠道/状态检索，因此需要独立的入口，
 * 避免两个安全边界混在同一个方法签名上。
 */
@Service
@RequiredArgsConstructor
public class NotificationAuditService {

    /** 通知列表与投递审计列表改造前的默认条数：pageSize 缺省时回落，避免 PageQuery 默认的"查全部"。 */
    private static final int DEFAULT_PAGE_SIZE = 50;

    private final NailNotificationMapper notifications;

    @Transactional(readOnly = true)
    public TableDataInfo<NailNotification> listNotifications(String tenantId, Long consumerId, String bizType,
        PageQuery pageQuery) {
        Page<NailNotification> page = notifications.selectPageByTenant(
            NailPageQueries.withDefaultSize(pageQuery, DEFAULT_PAGE_SIZE).build(), tenantId, consumerId,
            blankToNull(bizType));
        return TableDataInfo.build(page);
    }

    @Transactional(readOnly = true)
    public TableDataInfo<NailNotificationDelivery> listDeliveries(String tenantId, String channel, String status,
        Long notificationId, PageQuery pageQuery) {
        Page<NailNotificationDelivery> page = notifications.selectPageDeliveries(
            NailPageQueries.withDefaultSize(pageQuery, DEFAULT_PAGE_SIZE).build(), tenantId,
            blankToNull(channel), blankToNull(status), notificationId);
        return TableDataInfo.build(page);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}