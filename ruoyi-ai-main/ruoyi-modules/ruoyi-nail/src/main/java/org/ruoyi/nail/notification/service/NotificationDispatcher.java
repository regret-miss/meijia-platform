package org.ruoyi.nail.notification.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.nail.notification.domain.NailNotification;
import org.ruoyi.nail.notification.domain.NailNotificationDelivery;
import org.ruoyi.nail.notification.domain.NailNotificationTemplate;
import org.ruoyi.nail.notification.domain.NailOutboxEvent;
import org.ruoyi.nail.notification.gateway.NotificationChannelGateway;
import org.ruoyi.nail.notification.gateway.NotificationChannelGatewayRouter;
import org.ruoyi.nail.notification.gateway.NotificationSendCommand;
import org.ruoyi.nail.notification.gateway.NotificationSkipException;
import org.ruoyi.nail.notification.mapper.NailNotificationMapper;
import org.ruoyi.nail.notification.mapper.NailOutboxMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * Outbox dispatcher: converts committed business events into consumer notifications. Mirrors the
 * {@code TouchDispatchJob} scheduling pattern (@Scheduled + per-event try/catch). Idempotency:
 * every notification reuses its outbox event id as primary key, so a crash between insert and
 * markDispatched replays into a duplicate-key that is acknowledged instead of duplicating.
 * External channels (SMS / WeChat subscribe) send through {@link NotificationChannelGateway}s; a
 * gateway failure marks the delivery FAILED and rethrows so the outbox backoff retries, while an
 * already-SENT delivery row is never re-sent on redelivery.
 *
 * <p>文案解析顺序：租户启用中的 {@code nail_notification_template} 行 → {@link #TEMPLATES} 代码常量。
 * 缺行/停用/被删除都回退代码常量，所以建表本身不改变任何线上文案；反之，代码常量表里没有的
 * 事件类型一旦建了启用模板就会被派发（运营的显式选择）。派发与否仍由代码常量表与模板共同决定：
 * 两者都没有时按"无 P0 模板"确认掉，避免队列被堵。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NotificationDispatcher {

    private static final Map<String, String> TEMPLATES = Map.of(
        "ORDER_CREATED", "订单已创建",
        "ORDER_PAID", "订单支付成功",
        "ORDER_CANCELLED", "订单已取消",
        "ORDER_SHIPPED", "订单已发货",
        "AFTERSALE_RESOLVED", "售后已办结",
        "REFUND_SUCCEEDED", "退款已到账");

    private final NailOutboxMapper outbox;
    private final NailNotificationMapper notifications;
    private final NotificationChannelGatewayRouter channelGateways;
    private final NotificationTemplateService templates;

    @Scheduled(fixedDelayString = "${nail.notification.dispatch-delay:3000}")
    public void dispatchDue() {
        List<NailOutboxEvent> events = outbox.claimDue(new Date(), 50);
        for (NailOutboxEvent event : events) {
            try {
                dispatch(event);
            } catch (RuntimeException failure) {
                int attempts = event.getAttemptCount() == null ? 0 : event.getAttemptCount();
                int backoffSeconds = 30 << Math.min(attempts, 10);
                outbox.markFailed(event.getId(), backoffSeconds, safeError(failure));
                log.warn("Notification dispatch failed, tenantId={}, eventId={}, nextBackoff={}s",
                    event.getTenantId(), event.getId(), backoffSeconds, failure);
            }
        }
    }

    private void dispatch(NailOutboxEvent event) {
        String fallbackTitle = TEMPLATES.get(event.getEventType());
        NailNotificationTemplate template = templates.resolve(event.getTenantId(), event.getEventType());
        if (fallbackTitle == null && template == null) {
            // No P0 template for this event type; acknowledge so it never blocks the queue.
            outbox.markDispatched(event.getId());
            return;
        }
        Long orderId = parseOrderId(event.getBizKey());
        if (orderId == null) {
            outbox.markDispatched(event.getId());
            return;
        }
        NailNotificationMapper.OrderRef order = notifications.orderForEvent(event.getTenantId(), orderId);
        if (order == null) {
            // Order rows are never deleted in P0; a missing row means a stale event, acknowledge it.
            outbox.markDispatched(event.getId());
            return;
        }
        Map<String, String> variables = templates.variables(event.getPayload(), event.getEventType(), orderId,
            order.getOrderNo());
        String title = template == null
            ? fallbackTitle
            : templates.apply(template.getTitle(), variables);
        String body = template == null
            ? title + "，订单号 " + order.getOrderNo()
            : templates.apply(template.getBody(), variables);
        NailNotification notification = new NailNotification();
        notification.setId(event.getId());
        notification.setTenantId(event.getTenantId());
        notification.setConsumerId(order.getConsumerId());
        notification.setTemplateCode(event.getEventType());
        notification.setTitle(title);
        notification.setBody(body);
        notification.setBizType(template != null ? template.getBizType()
            : ("AFTERSALE_RESOLVED".equals(event.getEventType()) ? "AFTERSALE" : "ORDER"));
        notification.setBizId(orderId);
        notification.setReadFlag(0);
        try {
            notifications.insertNotification(notification);
        } catch (DuplicateKeyException replayed) {
            // The notification row already exists from a crashed/partial delivery: converge the
            // external channels (only non-SENT deliveries re-send) and finalize the outbox event.
            deliver(event.getTenantId(), notification, order.getOrderNo());
            outbox.markDispatched(event.getId());
            return;
        }
        deliver(event.getTenantId(), notification, order.getOrderNo());
        if (outbox.markDispatched(event.getId()) != 1) {
            // CAS lost to another worker; it owns the outcome for this event.
            log.info("Outbox event already dispatched elsewhere, tenantId={}, eventId={}",
                event.getTenantId(), event.getId());
        }
    }

    private void deliver(String tenantId, NailNotification notification, String orderNo) {
        insertDelivery(tenantId, notification.getId(), "INAPP", "PENDING");
        notifications.markDeliverySent(tenantId, notification.getId(), "INAPP", new Date());
        for (String channel : List.of("WECHAT_SUBSCRIBE", "SMS")) {
            insertDelivery(tenantId, notification.getId(), channel, "PENDING");
            sendExternal(tenantId, notification, orderNo, channel);
        }
    }

    /**
     * Sends one external channel with three-tier bookkeeping: no wired gateway or a controlled
     * skip (no contact / unsubscribed) lands SKIPPED; a gateway failure lands FAILED and rethrows
     * so the outbox schedules the retry; success lands SENT. An already-SENT row from a previous
     * partial delivery is authoritative — the channel is never re-sent on redelivery.
     */
    private void sendExternal(String tenantId, NailNotification notification, String orderNo, String channel) {
        NotificationChannelGateway gateway = channelGateways.find(channel);
        if (gateway == null) {
            notifications.markDeliverySkipped(tenantId, notification.getId(), channel);
            return;
        }
        NailNotificationDelivery delivery = notifications.findDelivery(tenantId, notification.getId(), channel);
        if (delivery != null && "SENT".equals(delivery.getStatus())) {
            return;
        }
        try {
            gateway.send(new NotificationSendCommand(tenantId, notification.getId(), notification.getConsumerId(),
                notification.getTemplateCode(), notification.getTitle(), notification.getBody(), orderNo, channel));
            notifications.markDeliverySent(tenantId, notification.getId(), channel, new Date());
        } catch (NotificationSkipException skip) {
            notifications.markDeliverySkipped(tenantId, notification.getId(), channel);
        } catch (RuntimeException failure) {
            notifications.markDeliveryFailed(tenantId, notification.getId(), channel, safeError(failure));
            throw failure;
        }
    }

    private void insertDelivery(String tenantId, Long notificationId, String channel, String status) {
        NailNotificationDelivery delivery = new NailNotificationDelivery();
        delivery.setId(IdWorker.getId());
        delivery.setTenantId(tenantId);
        delivery.setNotificationId(notificationId);
        delivery.setChannel(channel);
        delivery.setStatus(status);
        delivery.setAttemptCount(0);
        try {
            notifications.insertDelivery(delivery);
        } catch (DuplicateKeyException replayed) {
            // The delivery row already exists from a previous attempt; its status is authoritative.
        }
    }

    private Long parseOrderId(String bizKey) {
        try {
            return Long.valueOf(bizKey);
        } catch (NumberFormatException malformed) {
            return null;
        }
    }

    private String safeError(Throwable failure) {
        String raw = failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
        return raw.length() <= 300 ? raw : raw.substring(0, 300);
    }
}
