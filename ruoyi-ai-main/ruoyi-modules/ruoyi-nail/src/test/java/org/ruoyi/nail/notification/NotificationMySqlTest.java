package org.ruoyi.nail.notification;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.nail.notification.gateway.NotificationChannelGateway;
import org.ruoyi.nail.notification.gateway.NotificationChannelGatewayRouter;
import org.ruoyi.nail.notification.gateway.NotificationSendCommand;
import org.ruoyi.nail.notification.gateway.NotificationSkipException;
import org.ruoyi.nail.notification.mapper.NailNotificationMapper;
import org.ruoyi.nail.notification.mapper.NailOutboxMapper;
import org.ruoyi.nail.notification.service.NotificationDispatcher;
import org.ruoyi.nail.payment.PaymentMySqlTestSupport;
import org.ruoyi.nail.shared.exception.NailBusinessException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Outbox → notification conversion must be exactly-once per event and drive the unread badge. */
@Tag("dev")
@EnabledIfSystemProperty(named = "nail.test.mysql", matches = "true")
class NotificationMySqlTest extends PaymentMySqlTestSupport {

    @Test
    void dispatcherConvertsOrderPaidIntoExactlyOneNotification() throws Exception {
        long orderId = createOrder("request-notif-0001");
        payments.prepay(TENANT, CONSUMER, orderId, "pay-req-0007");
        assertEquals("PROCESSED", mockNotify(orderNo(orderId), 39800L, "NTF-NOTIF-0001"));
        dispatcher.dispatchDue();
        // ORDER_CREATED and ORDER_PAID both map to notifications; PAYMENT_SUCCEEDED has no P0 template.
        assertEquals(2, count("nail_notification"));
        assertEquals(1, countWhere("nail_notification", "template_code = 'ORDER_PAID'"));
        assertEquals("订单支付成功", jdbc.queryForObject(
            "SELECT title FROM nail_notification WHERE template_code = 'ORDER_PAID'", String.class));
        assertEquals(CONSUMER, jdbc.queryForObject(
            "SELECT consumer_id FROM nail_notification WHERE template_code = 'ORDER_PAID'", Long.class));
        assertEquals("ORDER", jdbc.queryForObject(
            "SELECT biz_type FROM nail_notification WHERE template_code = 'ORDER_PAID'", String.class));
        long notificationId = jdbc.queryForObject(
            "SELECT id FROM nail_notification WHERE template_code = 'ORDER_PAID'", Long.class);
        assertEquals(3, countWhere("nail_notification_delivery", "notification_id = ?", notificationId));
        assertEquals(1, countWhere("nail_notification_delivery", "notification_id = ? AND channel = 'INAPP' AND status = 'SENT'", notificationId));
        assertEquals(2, countWhere("nail_notification_delivery", "notification_id = ? AND status = 'SKIPPED'", notificationId));
        assertEquals("DISPATCHED", jdbc.queryForObject(
            "SELECT status FROM nail_outbox_event WHERE event_type = 'ORDER_PAID'", String.class));
        // Replaying the event after a crash must not duplicate the notification.
        jdbc.update("UPDATE nail_outbox_event SET status = 'PENDING' WHERE event_type = 'ORDER_PAID'");
        dispatcher.dispatchDue();
        assertEquals(1, countWhere("nail_notification", "template_code = 'ORDER_PAID'"));
        assertEquals(2, count("nail_notification"));
    }

    @Test
    void unreadCountAndMarkRead() throws Exception {
        long orderId = createOrder("request-notif-0002");
        payments.prepay(TENANT, CONSUMER, orderId, "pay-req-0008");
        assertEquals("PROCESSED", mockNotify(orderNo(orderId), 39800L, "NTF-NOTIF-0002"));
        dispatcher.dispatchDue();
        List<Long> ids = jdbc.queryForList("SELECT id FROM nail_notification ORDER BY id", Long.class);
        assertEquals(2, ids.size());
        assertEquals(2, notificationQueries.unreadCount(TENANT, CONSUMER));
        assertEquals(2, notificationQueries.list(TENANT, CONSUMER, 10).size());
        assertEquals(1, notificationQueries.markRead(TENANT, CONSUMER, List.of(ids.get(0)), "request-read-0001"));
        assertEquals(1, notificationQueries.unreadCount(TENANT, CONSUMER));
        assertEquals(1, notificationQueries.markRead(TENANT, CONSUMER, List.of(ids.get(1)), "request-read-0002"));
        assertEquals(0, notificationQueries.unreadCount(TENANT, CONSUMER));
        // Re-marking read notifications is a no-op.
        assertEquals(0, notificationQueries.markRead(TENANT, CONSUMER, ids, "request-read-0003"));
    }

    @Test
    void deadOutboxEventRetryFeedsBackIntoTheDispatcher() throws Exception {
        long orderId = createOrder("request-outbox-0001");
        payments.prepay(TENANT, CONSUMER, orderId, "pay-req-o0001");
        assertEquals("PROCESSED", mockNotify(orderNo(orderId), 39800L, "NTF-OUTBOX-0001"));
        // A dead ORDER_SHIPPED event sits in the exception queue and the dispatcher ignores it.
        jdbc.update("""
            INSERT INTO nail_outbox_event (id, tenant_id, event_type, biz_key, payload, status, attempt_count, max_attempts)
            VALUES (999001, ?, 'ORDER_SHIPPED', ?, '{}', 'DEAD', 5, 5)
            """, TENANT, String.valueOf(orderId));
        dispatcher.dispatchDue();
        assertEquals(0, countWhere("nail_notification", "template_code = 'ORDER_SHIPPED'"));
        assertEquals(1, outboxQueries.listRecent(TENANT, "DEAD", new PageQuery(50, 1)).getRows().size());
        assertEquals(1, outboxQueries.statusCounts(TENANT).stream()
            .filter(c -> "DEAD".equals(c.getStatus())).findFirst().orElseThrow().getEventCount());
        // Repair: retry re-enables dispatch after the root cause was fixed.
        outboxQueries.retryDead(TENANT, 999001L);
        assertEquals(0, outboxQueries.listRecent(TENANT, "DEAD", new PageQuery(50, 1)).getRows().size());
        // A second retry hits the state pre-check: the event is PENDING now, not DEAD.
        NailBusinessException invalid = assertThrows(NailBusinessException.class,
            () -> outboxQueries.retryDead(TENANT, 999001L));
        assertEquals("NAIL_NOTIFICATION_OUTBOX_STATE_INVALID", invalid.getErrorCode().getCode());
        dispatcher.dispatchDue();
        assertEquals(1, countWhere("nail_notification", "template_code = 'ORDER_SHIPPED'"));
        assertEquals("DISPATCHED", jdbc.queryForObject(
            "SELECT status FROM nail_outbox_event WHERE id = 999001", String.class));
        // Cross-tenant retry cannot see the event.
        NailBusinessException notFound = assertThrows(NailBusinessException.class,
            () -> outboxQueries.retryDead("tenant-b", 999001L));
        assertEquals("NAIL_NOTIFICATION_OUTBOX_NOT_FOUND", notFound.getErrorCode().getCode());
    }

    @Test
    void gatewayFailureMarksDeliveryFailedAndRetriesWithoutDuplicateSend() throws Exception {
        StubGateway sms = new StubGateway("SMS");
        sms.failure = new IllegalStateException("sms gateway down");
        NotificationDispatcher retrying = dispatcherWith(sms);
        long orderId = createOrder("request-notif-0011");
        payments.prepay(TENANT, CONSUMER, orderId, "pay-req-0011");
        assertEquals("PROCESSED", mockNotify(orderNo(orderId), 39800L, "NTF-NOTIF-0011"));
        retrying.dispatchDue();
        // INAPP still delivered; the failing SMS channel is FAILED with its error ledgered and the
        // outbox events stay un-dispatched for the next round; the unwired WeChat channel is SKIPPED.
        assertEquals(2, countWhere("nail_notification_delivery", "channel = 'SMS' AND status = 'FAILED'"));
        assertEquals(2, countWhere("nail_notification_delivery",
            "channel = 'WECHAT_SUBSCRIBE' AND status = 'SKIPPED'"));
        assertEquals(2, countWhere("nail_notification_delivery", "channel = 'INAPP' AND status = 'SENT'"));
        // Only the template-less PAYMENT_SUCCEEDED event acknowledges; the two notified events wait.
        assertEquals(1, countWhere("nail_outbox_event", "status = 'DISPATCHED'"));
        int failedAttempts = jdbc.queryForObject(
            "SELECT attempt_count FROM nail_notification_delivery WHERE channel = 'SMS' LIMIT 1", Integer.class);
        assertTrue(failedAttempts >= 1, "失败投递必须累计尝试次数");
        String lastError = jdbc.queryForObject(
            "SELECT last_error FROM nail_notification_delivery WHERE channel = 'SMS' LIMIT 1", String.class);
        assertEquals("sms gateway down", lastError);

        // Root cause fixed: the retry converges the FAILED deliveries without duplicating rows.
        sms.failure = null;
        jdbc.update("UPDATE nail_outbox_event SET next_attempt_time = NOW(3) WHERE status = 'PENDING'");
        retrying.dispatchDue();
        assertEquals(2, countWhere("nail_notification_delivery", "channel = 'SMS' AND status = 'SENT'"));
        // 2 notifications × 3 channels, unchanged by the retry — no duplicate delivery rows.
        assertEquals(6, count("nail_notification_delivery"));
        assertEquals(3, countWhere("nail_outbox_event", "status = 'DISPATCHED'"));
        // Two notifications × two attempts: the failing first round and the succeeding retry.
        assertEquals(4, sms.calls);

        // A replayed event after full success never re-sends any channel.
        jdbc.update("UPDATE nail_outbox_event SET status = 'PENDING', next_attempt_time = NOW(3)");
        retrying.dispatchDue();
        assertEquals(4, sms.calls);
    }

    @Test
    void gatewaySkipMarksDeliverySkippedWithoutOutboxRetry() throws Exception {
        StubGateway sms = new StubGateway("SMS");
        sms.skip = true;
        NotificationDispatcher skipping = dispatcherWith(sms);
        long orderId = createOrder("request-notif-0012");
        payments.prepay(TENANT, CONSUMER, orderId, "pay-req-0012");
        assertEquals("PROCESSED", mockNotify(orderNo(orderId), 39800L, "NTF-NOTIF-0012"));
        skipping.dispatchDue();
        assertEquals(2, countWhere("nail_notification_delivery", "channel = 'SMS' AND status = 'SKIPPED'"));
        assertEquals(3, countWhere("nail_outbox_event", "status = 'DISPATCHED'"));
    }

    @Test
    void auditFeedsLocateFailedDeliveriesAndSentNotifications() throws Exception {
        StubGateway sms = new StubGateway("SMS");
        sms.failure = new IllegalStateException("sms gateway down");
        NotificationDispatcher retrying = dispatcherWith(sms);
        long orderId = createOrder("request-notif-0013");
        payments.prepay(TENANT, CONSUMER, orderId, "pay-req-0013");
        assertEquals("PROCESSED", mockNotify(orderNo(orderId), 39800L, "NTF-NOTIF-0013"));
        retrying.dispatchDue();

        // 站内通知审计：消费者/业务类型过滤与租户隔离（分页参数由 PageQuery 透传）。
        assertEquals(2, notificationAudit.listNotifications(TENANT, null, null, new PageQuery(50, 1))
            .getRows().size());
        assertEquals(2, notificationAudit.listNotifications(TENANT, CONSUMER, "ORDER", new PageQuery(50, 1))
            .getRows().size());
        assertTrue(notificationAudit.listNotifications(TENANT, 999_999L, null, new PageQuery(50, 1))
            .getRows().isEmpty());
        assertTrue(notificationAudit.listNotifications(TENANT, null, "AFTERSALE", new PageQuery(50, 1))
            .getRows().isEmpty());
        assertTrue(notificationAudit.listNotifications("tenant-b", null, null, new PageQuery(50, 1))
            .getRows().isEmpty());

        // 投递审计：能定位到"哪个通道失败了、失败原因是什么、试了几次"。
        var failed = notificationAudit.listDeliveries(TENANT, "SMS", "FAILED", null, new PageQuery(50, 1))
            .getRows();
        assertEquals(2, failed.size());
        assertEquals("sms gateway down", failed.get(0).getLastError());
        assertTrue(failed.get(0).getAttemptCount() >= 1);
        assertEquals(2, notificationAudit.listDeliveries(TENANT, null, "SKIPPED", null, new PageQuery(50, 1))
            .getRows().size());
        assertEquals(2, notificationAudit.listDeliveries(TENANT, null, "SENT", null, new PageQuery(50, 1))
            .getRows().size());
        long notificationId = jdbc.queryForObject(
            "SELECT id FROM nail_notification WHERE template_code = 'ORDER_PAID'", Long.class);
        assertEquals(3, notificationAudit.listDeliveries(TENANT, null, null, notificationId, new PageQuery(50, 1))
            .getRows().size());
        assertTrue(notificationAudit.listDeliveries(TENANT, null, null, 999_999L, new PageQuery(50, 1))
            .getRows().isEmpty());
        assertTrue(notificationAudit.listDeliveries("tenant-b", null, null, null, new PageQuery(50, 1))
            .getRows().isEmpty());
    }

    private NotificationDispatcher dispatcherWith(NotificationChannelGateway... gateways) {
        return new NotificationDispatcher(context.getBean(NailOutboxMapper.class),
            context.getBean(NailNotificationMapper.class), new NotificationChannelGatewayRouter(List.of(gateways)),
            notificationTemplates);
    }

    /** Deterministic test channel: supports one channel, records calls, fails or skips on demand. */
    private static class StubGateway implements NotificationChannelGateway {
        private final String channel;
        int calls;
        RuntimeException failure;
        boolean skip;

        private StubGateway(String channel) {
            this.channel = channel;
        }

        @Override public boolean supports(String target) {
            return channel.equals(target);
        }

        @Override public void send(NotificationSendCommand command) {
            calls++;
            if (skip) {
                throw new NotificationSkipException("consumer unreachable");
            }
            if (failure != null) {
                throw failure;
            }
        }
    }
}
