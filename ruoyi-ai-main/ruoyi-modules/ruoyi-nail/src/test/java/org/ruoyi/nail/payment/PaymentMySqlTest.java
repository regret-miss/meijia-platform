package org.ruoyi.nail.payment;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.ruoyi.nail.payment.domain.NailRefundOrder;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.trade.service.NailOrderStateService;

import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** High-risk payment path: prepay idempotency, callback dedupe, amount trust and refund CAS. */
@Tag("dev")
@EnabledIfSystemProperty(named = "nail.test.mysql", matches = "true")
class PaymentMySqlTest extends PaymentMySqlTestSupport {

    private static final long TOTAL = 39800L; // 19900 cents x 2

    @Test
    void prepayIsIdempotentPerRequestId() {
        long orderId = createOrder("request-prepay-0001");
        var first = payments.prepay(TENANT, CONSUMER, orderId, "pay-req-0001");
        var replay = payments.prepay(TENANT, CONSUMER, orderId, "pay-req-0001");
        assertEquals(first.paymentOrderId(), replay.paymentOrderId());
        assertEquals(1, count("nail_payment_order"));
        // A different request id on the same pending order must reuse the active payment attempt.
        var secondRequest = payments.prepay(TENANT, CONSUMER, orderId, "pay-req-0002");
        assertEquals(first.paymentOrderId(), secondRequest.paymentOrderId());
        assertEquals(1, count("nail_payment_order"));
        assertTrue(first.prepayToken().startsWith("MOCK-"));
        assertEquals(TOTAL, first.amount());
        assertEquals("CREATED", jdbc.queryForObject("SELECT status FROM nail_payment_order", String.class));
    }

    @Test
    void duplicateNotifyProcessesOnce() throws Exception {
        long orderId = createOrder("request-notify-0001");
        payments.prepay(TENANT, CONSUMER, orderId, "pay-req-0003");
        String orderNo = orderNo(orderId);
        assertEquals("PROCESSED", mockNotify(orderNo, TOTAL, "NTF-DUP-0001"));
        assertEquals("DUPLICATED", mockNotify(orderNo, TOTAL, "NTF-DUP-0001"));
        assertEquals("CONFIRMED", orderField(orderId, "order_status"));
        assertEquals("PAID", orderField(orderId, "payment_status"));
        assertEquals("PAID", jdbc.queryForObject("SELECT status FROM nail_payment_order", String.class));
        assertEquals(1, count("nail_payment_transaction"));
        assertEquals("NTF-DUP-0001", jdbc.queryForObject("SELECT notify_id FROM nail_payment_transaction", String.class));
        assertEquals(1, count("nail_payment_notification"));
        assertEquals("PROCESSED", jdbc.queryForObject("SELECT outcome FROM nail_payment_notification", String.class));
        assertEquals(3, count("nail_outbox_event"));
        assertEquals(1, countWhere("nail_outbox_event", "event_type = 'ORDER_PAID'"));
        assertEquals(1, countWhere("nail_outbox_event", "event_type = 'PAYMENT_SUCCEEDED'"));
    }

    @Test
    void amountMismatchRejected() throws Exception {
        long orderId = createOrder("request-notify-0002");
        payments.prepay(TENANT, CONSUMER, orderId, "pay-req-0004");
        String orderNo = orderNo(orderId);
        NailBusinessException mismatch = assertThrows(NailBusinessException.class,
            () -> mockNotify(orderNo, TOTAL + 100, "NTF-BAD-0001"));
        assertEquals("NAIL_PAYMENT_AMOUNT_MISMATCH", mismatch.getErrorCode().getCode());
        assertEquals("UNPAID", orderField(orderId, "payment_status"));
        assertEquals(0, count("nail_payment_transaction"));
        assertEquals("REJECTED", jdbc.queryForObject("SELECT outcome FROM nail_payment_notification", String.class));
        // A tampered signature is rejected before any business handling.
        NailBusinessException signature = assertThrows(NailBusinessException.class,
            () -> mockNotify(orderNo, TOTAL, "NTF-BAD-0002", "not-the-secret", true));
        assertEquals("NAIL_PAYMENT_NOTIFY_INVALID", signature.getErrorCode().getCode());
        assertEquals(0, count("nail_payment_transaction"));
        // The rejected notify id can be corrected and replayed with a proper amount.
        assertEquals("PROCESSED", mockNotify(orderNo, TOTAL, "NTF-BAD-0001"));
        assertEquals("PAID", orderField(orderId, "payment_status"));
    }

    @Test
    void concurrentIdenticalNotifySettlesExactlyOnce() throws Exception {
        long orderId = createOrder("request-notify-0003");
        payments.prepay(TENANT, CONSUMER, orderId, "pay-req-0006");
        String orderNo = orderNo(orderId);
        String payload = PAYLOAD_JSON.writeValueAsString(java.util.Map.of(
            "orderNo", orderNo, "amountCents", TOTAL, "notifyId", "NTF-RACE-0001", "success", true));
        var executor = java.util.concurrent.Executors.newFixedThreadPool(10);
        try {
            var tasks = java.util.stream.IntStream.range(0, 20)
                .<java.util.concurrent.Callable<String>>mapToObj(i -> () -> payments.handleNotification(TENANT,
                    mockProvider, mockNotification(payload), "NTF-RACE-0001"))
                .toList();
            var outcomes = new java.util.HashSet<String>();
            for (var result : executor.invokeAll(tasks)) {
                outcomes.add(result.get(15, java.util.concurrent.TimeUnit.SECONDS));
            }
            assertTrue(outcomes.stream().allMatch(o -> o.equals("PROCESSED") || o.equals("DUPLICATED")),
                "并发回调只能出现 PROCESSED/DUPLICATED，实际 " + outcomes);
        } finally {
            executor.shutdownNow();
        }
        // Exactly one settlement fact and one order advance survived the race (§9.2 case 2).
        assertEquals(1, count("nail_payment_transaction"));
        assertEquals(1, countWhere("nail_payment_notification", "outcome = 'PROCESSED'"));
        assertEquals("CONFIRMED", orderField(orderId, "order_status"));
        assertEquals("PAID", orderField(orderId, "payment_status"));
        assertEquals(1, countWhere("nail_order_transition", "operation = 'PAY_SUCCESS'"));
        assertEquals(1, countWhere("nail_outbox_event", "event_type = 'PAYMENT_SUCCEEDED'"));
    }

    @Test
    void crossTenantOrderAccessIsRefused() throws Exception {
        long orderId = createOrder("request-tenant-0001");
        payments.prepay(TENANT, CONSUMER, orderId, "pay-req-0007");
        // Tenant B must not see, prepay or refund tenant A's order (§9.2 case 1, 404 not 403).
        NailBusinessException prepayDenied = assertThrows(NailBusinessException.class,
            () -> payments.prepay("tenant-b", CONSUMER, orderId, "pay-req-0008"));
        assertEquals("NAIL_TRADE_ORDER_NOT_FOUND", prepayDenied.getErrorCode().getCode());
        NailBusinessException refundDenied = assertThrows(NailBusinessException.class,
            () -> payments.createRefund("tenant-b", orderId, TOTAL, "越权退款", "refund-req-0009", 7L));
        assertEquals("NAIL_TRADE_ORDER_NOT_FOUND", refundDenied.getErrorCode().getCode());
        // A tenant-B callback for a tenant-A order number must not settle anything.
        String payload = PAYLOAD_JSON.writeValueAsString(java.util.Map.of(
            "orderNo", orderNo(orderId), "amountCents", TOTAL, "notifyId", "NTF-TENANT-0001", "success", true));
        NailBusinessException notifyDenied = assertThrows(NailBusinessException.class,
            () -> payments.handleNotification("tenant-b", mockProvider, mockNotification(payload), "NTF-TENANT-0001"));
        assertEquals("NAIL_PAYMENT_ORDER_NOT_FOUND", notifyDenied.getErrorCode().getCode());
        assertEquals("UNPAID", orderField(orderId, "payment_status"));
        assertEquals(0, count("nail_payment_transaction"));
    }

    @Test
    void fullRefundClosesOrderAndIdempotent() throws Exception {
        long orderId = createOrder("request-refund-0001");
        payments.prepay(TENANT, CONSUMER, orderId, "pay-req-0005");
        assertEquals("PROCESSED", mockNotify(orderNo(orderId), TOTAL, "NTF-REFUND-0001"));
        // Refunding more than the refundable balance is rejected before any state moves.
        NailBusinessException exceeds = assertThrows(NailBusinessException.class,
            () -> payments.createRefund(TENANT, orderId, TOTAL + 1, "多退了", "refund-req-0001", 7L));
        assertEquals("NAIL_PAYMENT_REFUND_EXCEEDS", exceeds.getErrorCode().getCode());
        assertEquals(0, count("nail_refund_order"));
        var refund = payments.createRefund(TENANT, orderId, TOTAL, "七天无理由", "refund-req-0001", 7L);
        assertEquals("SUCCESS", refund.status());
        assertEquals("REFUNDED", orderField(orderId, "payment_status"));
        assertEquals("CLOSED", orderField(orderId, "order_status"));
        assertEquals(TOTAL, jdbc.queryForObject("SELECT refunded_amount FROM nail_payment_transaction", Long.class));
        assertEquals(1, count("nail_refund_order"));
        assertEquals(1, countWhere("nail_outbox_event", "event_type = 'REFUND_SUCCEEDED'"));
        assertEquals(4, count("nail_order_transition"));
        // Replay with the same refund request id returns the original refund order.
        var replayed = payments.createRefund(TENANT, orderId, TOTAL, "七天无理由", "refund-req-0001", 7L);
        assertEquals(refund.refundId(), replayed.refundId());
        assertTrue(replayed.replayed());
        assertEquals(1, count("nail_refund_order"));
        // The closed order no longer accepts refunds.
        NailBusinessException closed = assertThrows(NailBusinessException.class,
            () -> payments.createRefund(TENANT, orderId, 100L, "再来一笔", "refund-req-0002", 7L));
        assertEquals("NAIL_PAYMENT_STATE_INVALID", closed.getErrorCode().getCode());
        assertEquals(1, count("nail_refund_order"));
    }

    @Test
    void auditFeedsAreTenantScopedAndOrderFilterable() throws Exception {
        long paidOrder = createOrder("request-audit-0001");
        long otherOrder = createOrder("request-audit-0002");
        payments.prepay(TENANT, CONSUMER, paidOrder, "pay-req-audit-0001");
        assertEquals("PROCESSED", mockNotify(orderNo(paidOrder), TOTAL, "NTF-AUDIT-0001"));
        var refund = payments.createRefund(TENANT, paidOrder, 10000L, "部分退款", "refund-req-audit-0001", 7L);
        assertEquals("SUCCESS", refund.status());

        var feed = payments.listTransactions(TENANT, null, 20);
        assertEquals(1, feed.size());
        var row = feed.get(0);
        assertEquals(paidOrder, row.orderId());
        assertEquals(TOTAL, row.amount());
        assertEquals(10000L, row.refundedAmount());
        assertEquals("SUCCESS", row.status());
        assertEquals("MOCK", row.provider());
        assertTrue(row.providerTxnId() != null && !row.providerTxnId().isBlank());
        assertTrue(row.paidTime() != null);

        // 订单维度过滤：未支付订单没有到账事实；退款流水同样按订单过滤。
        assertTrue(payments.listTransactions(TENANT, otherOrder, 20).isEmpty());
        assertEquals(1, payments.listTransactions(TENANT, paidOrder, 20).size());
        var orderRefunds = payments.listRefunds(TENANT, paidOrder, 20);
        assertEquals(1, orderRefunds.size());
        assertEquals(refund.refundId(), orderRefunds.get(0).refundId());
        assertTrue(payments.listRefunds(TENANT, otherOrder, 20).isEmpty());

        // 另一租户在任何过滤条件下都看不到本租户的资金事实。
        assertTrue(payments.listTransactions("tenant-b", null, 20).isEmpty());
        assertTrue(payments.listTransactions("tenant-b", paidOrder, 20).isEmpty());
        assertTrue(payments.listRefunds("tenant-b", null, 20).isEmpty());
        assertTrue(payments.listRefunds("tenant-b", paidOrder, 20).isEmpty());

        // limit 被夹取到 1..100，避免审计接口被用来拉全量资金数据。
        assertEquals(1, payments.listTransactions(TENANT, null, 0).size());
        assertEquals(1, payments.listTransactions(TENANT, null, -5).size());
        assertEquals(1, payments.listRefunds(TENANT, null, 0).size());
        assertEquals(1, payments.listRefunds(TENANT, null, -5).size());
    }

    @Test
    void reconcileComparesLocalSettlementAgainstProviderBill() throws Exception {
        long orderId = createOrder("request-recon-0001");
        payments.prepay(TENANT, CONSUMER, orderId, "pay-req-0006");
        assertEquals("PROCESSED", mockNotify(orderNo(orderId), TOTAL, "NTF-RECON-0001"));
        java.time.LocalDate bizDate = java.time.LocalDate.now();
        var ok = payments.generateRecord(TENANT, "MOCK", bizDate, TOTAL);
        assertEquals("OK", ok.getStatus());
        assertEquals(0L, ok.getDiffAmount());
        var diff = payments.generateRecord(TENANT, "MOCK", bizDate, TOTAL - 100);
        assertEquals("DIFF", diff.getStatus());
        assertEquals(1, count("nail_reconciliation_record"));
        assertEquals(1, payments.reconciliations(TENANT, bizDate).size());
    }

    @Test
    void queryProviderRecoversLostCallbackAndReplaysIdempotently() {
        long orderId = createOrder("request-query-0001");
        var prepay = payments.prepay(TENANT, CONSUMER, orderId, "pay-req-q0001");
        // Provider has not confirmed anything yet: the query is a no-op.
        var notPaid = payments.queryProvider(TENANT, prepay.paymentOrderId());
        assertEquals("NOT_PAID", notPaid.providerState());
        assertEquals("UNPAID", orderField(orderId, "payment_status"));
        // Provider confirms the payment without delivering the callback (lost-callback replay).
        mockProvider.markPaid(orderNo(orderId));
        var settled = payments.queryProvider(TENANT, prepay.paymentOrderId());
        assertEquals("PAID", settled.providerState());
        assertTrue(settled.settled());
        assertEquals("CONFIRMED", orderField(orderId, "order_status"));
        assertEquals("PAID", orderField(orderId, "payment_status"));
        assertEquals(1, count("nail_payment_transaction"));
        assertEquals(1, countWhere("nail_order_transition", "operation = 'PAY_SUCCESS'"));
        assertEquals(1, countWhere("nail_outbox_event", "event_type = 'PAYMENT_SUCCEEDED'"));
        // Replay must report the standing settlement without creating a second transaction.
        var replay = payments.queryProvider(TENANT, prepay.paymentOrderId());
        assertEquals("PAID", replay.providerState());
        assertFalse(replay.settled());
        assertEquals(1, count("nail_payment_transaction"));
    }

    @Test
    void queryProviderCrossTenantIsRefused() {
        long orderId = createOrder("request-query-0002");
        var prepay = payments.prepay(TENANT, CONSUMER, orderId, "pay-req-q0002");
        NailBusinessException denied = assertThrows(NailBusinessException.class,
            () -> payments.queryProvider("tenant-b", prepay.paymentOrderId()));
        assertEquals("NAIL_PAYMENT_ORDER_NOT_FOUND", denied.getErrorCode().getCode());
        assertEquals("UNPAID", orderField(orderId, "payment_status"));
    }

    @Test
    void reconciliationSweepSettlesOnlyProviderPaidOrders() {
        long orderId = createOrder("request-sweep-0001");
        payments.prepay(TENANT, CONSUMER, orderId, "pay-req-s0001");
        // Nothing confirmed at the provider: the sweep must not advance local state.
        assertEquals(0, payments.sweepUnsettledPayments(20));
        assertEquals("UNPAID", orderField(orderId, "payment_status"));
        // Provider confirms; the next sweep run settles it without any callback.
        mockProvider.markPaid(orderNo(orderId));
        assertEquals(1, payments.sweepUnsettledPayments(20));
        assertEquals("PAID", orderField(orderId, "payment_status"));
        // The settled order leaves the sweep pool.
        assertEquals(0, payments.sweepUnsettledPayments(20));
    }

    @Test
    void autoReconcileStaysManualWhenProviderHasNoBillFeed() throws Exception {
        long orderId = createOrder("request-autorecon-0001");
        payments.prepay(TENANT, CONSUMER, orderId, "pay-req-a0001");
        assertEquals("PROCESSED", mockNotify(orderNo(orderId), TOTAL, "NTF-AUTORECON-0001"));
        // MOCK has no bill feed: the loop must generate nothing, leaving the day manual.
        assertEquals(0, payments.autoReconcile(java.time.LocalDate.now()));
        assertEquals(0, count("nail_reconciliation_record"));
    }

    @Test
    void sweepSkipsExpiredPrepayOrders() {
        long orderId = createOrder("request-sweep-expired-0001");
        payments.prepay(TENANT, CONSUMER, orderId, "pay-req-sweep-expired");
        jdbc.update("UPDATE nail_payment_order SET expire_time = DATE_SUB(NOW(3), INTERVAL 1 HOUR)");
        mockProvider.markPaid(orderNo(orderId));
        // The expired prepay must leave the sweep pool even though the provider says PAID.
        assertEquals(0, payments.sweepUnsettledPayments(20));
        assertEquals("UNPAID", orderField(orderId, "payment_status"));
        assertEquals(0, count("nail_payment_transaction"));
    }

    @Test
    void providerPaidOnCancelledOrderWritesReconciliationConflict() {
        long orderId = createOrder("request-query-cancelled-0001");
        var prepay = payments.prepay(TENANT, CONSUMER, orderId, "pay-req-qc0001");
        orders.cancel(TENANT, CONSUMER, orderId, "cancel-req-qc0001", "用户取消");
        mockProvider.markPaid(orderNo(orderId));
        // Provider says PAID but the local order is CANCELLED: refuse and record the conflict.
        NailBusinessException conflict = assertThrows(NailBusinessException.class,
            () -> payments.queryProvider(TENANT, prepay.paymentOrderId()));
        assertEquals("NAIL_TRADE_STATE_INVALID", conflict.getErrorCode().getCode());
        assertEquals(1, countWhere("nail_reconciliation_record",
            "status = 'DIFF' AND detail LIKE CONCAT('%', ?, '%')", orderNo(orderId)));
        assertEquals(0, count("nail_payment_transaction"));
        assertEquals("UNPAID", orderField(orderId, "payment_status"));
    }

    @Test
    void localClosedPaymentRefusesProviderPaidAndWritesConflict() {
        long orderId = createOrder("request-query-closed-0001");
        var prepay = payments.prepay(TENANT, CONSUMER, orderId, "pay-req-qd0001");
        jdbc.update("UPDATE nail_payment_order SET status = 'CLOSED'");
        mockProvider.markPaid(orderNo(orderId));
        NailBusinessException conflict = assertThrows(NailBusinessException.class,
            () -> payments.queryProvider(TENANT, prepay.paymentOrderId()));
        assertEquals("NAIL_PAYMENT_STATE_INVALID", conflict.getErrorCode().getCode());
        assertEquals(1, countWhere("nail_reconciliation_record",
            "status = 'DIFF' AND detail LIKE CONCAT('%', ?, '%')", orderNo(orderId)));
        assertEquals(0, count("nail_payment_transaction"));
        assertEquals("UNPAID", orderField(orderId, "payment_status"));
    }

    @Test
    void definitiveChannelRejectionFailsRefundAndRevertsOrder() throws Exception {
        mockProvider.armDefinitiveFailure(1);
        try {
            long orderId = createOrder("request-refund-fail-0001");
            payments.prepay(TENANT, CONSUMER, orderId, "pay-req-fail-0001");
            assertEquals("PROCESSED", mockNotify(orderNo(orderId), TOTAL, "NTF-FAIL-0001"));
            NailBusinessException rejected = assertThrows(NailBusinessException.class,
                () -> payments.createRefund(TENANT, orderId, TOTAL, "测试退款", "refund-req-fail-0001", 7L));
            assertEquals(NailErrorCode.PAYMENT_PROVIDER_UNAVAILABLE, rejected.getErrorCode());
            // Definitive rejection: durable FAILED history, order reverted, zero money moved.
            assertEquals("FAILED", jdbc.queryForObject("SELECT status FROM nail_refund_order", String.class));
            assertEquals(1, countWhere("nail_refund_transition", "operation = 'FAIL'"));
            assertEquals("PAID", orderField(orderId, "payment_status"));
            assertEquals("CONFIRMED", orderField(orderId, "order_status"));
            assertEquals(0L, jdbc.queryForObject("SELECT refunded_amount FROM nail_payment_transaction", Long.class));
            // A fresh request id retries end-to-end on top of the failed history.
            var retry = payments.createRefund(TENANT, orderId, TOTAL, "测试退款", "refund-req-fail-0002", 7L);
            assertEquals("SUCCESS", retry.status());
            assertEquals("REFUNDED", orderField(orderId, "payment_status"));
            assertEquals(2, count("nail_refund_order"));
        } finally {
            mockProvider.armDefinitiveFailure(0);
        }
    }

    @Test
    void transportFailureKeepsRefundApplyingForSchedulerRecovery() throws Exception {
        mockProvider.armTransportFailure(true);
        long orderId;
        try {
            orderId = createOrder("request-refund-tx-0001");
            payments.prepay(TENANT, CONSUMER, orderId, "pay-req-tx-0001");
            assertEquals("PROCESSED", mockNotify(orderNo(orderId), TOTAL, "NTF-TX-0001"));
            NailBusinessException unavailable = assertThrows(NailBusinessException.class,
                () -> payments.createRefund(TENANT, orderId, TOTAL, "传输失败退款", "refund-req-tx-0001", 7L));
            assertEquals(NailErrorCode.PAYMENT_PROVIDER_UNAVAILABLE, unavailable.getErrorCode());
            // Unknown outcome must NOT be recorded as a failure: the row stays durable APPLYING.
            assertEquals("APPLYING", jdbc.queryForObject("SELECT status FROM nail_refund_order", String.class));
            assertEquals("REFUNDING", orderField(orderId, "payment_status"));
            assertEquals(1, jdbc.queryForObject("SELECT attempt_count FROM nail_refund_order", Integer.class));
        } finally {
            mockProvider.armTransportFailure(false);
        }
        // The scheduler converges via query-first recovery (NOT_FOUND -> resubmit -> settle).
        jdbc.update("UPDATE nail_refund_order SET next_attempt_time = NULL");
        assertEquals(1, payments.sweepStuckRefunds(20));
        assertEquals("SUCCESS", jdbc.queryForObject("SELECT status FROM nail_refund_order", String.class));
        assertEquals("REFUNDED", orderField(orderId, "payment_status"));
    }

    @Test
    void recoveryDefersWhileProviderStillProcessing() throws Exception {
        long orderId = createOrder("request-refund-proc-0001");
        payments.prepay(TENANT, CONSUMER, orderId, "pay-req-proc-0001");
        assertEquals("PROCESSED", mockNotify(orderNo(orderId), TOTAL, "NTF-PROC-0001"));
        NailRefundOrder applied = payments.applyRefund(TENANT, orderId, TOTAL, "处理中退款",
            "refund-req-proc-0001", NailOrderStateService.OPERATOR_OPERATOR, 7L, null);
        mockProvider.markRefundState(applied.getRefundNo(), "PROCESSING");
        jdbc.update("UPDATE nail_refund_order SET next_attempt_time = NULL WHERE id = ?", applied.getId());
        payments.sweepStuckRefunds(20);
        assertEquals("APPLYING", jdbc.queryForObject(
            "SELECT status FROM nail_refund_order WHERE id = ?", String.class, applied.getId()));
        assertEquals("REFUNDING", orderField(orderId, "payment_status"));
        Date next = jdbc.queryForObject(
            "SELECT next_attempt_time FROM nail_refund_order WHERE id = ?", Date.class, applied.getId());
        assertTrue(next.after(new Date()), "PROCESSING 必须推迟下次处理，而不是反复提交");
    }

    @Test
    void exhaustedRecoveryBudgetFailsTerminallyForHumanIntake() throws Exception {
        long orderId = createOrder("request-refund-budget-0001");
        payments.prepay(TENANT, CONSUMER, orderId, "pay-req-budget-0001");
        assertEquals("PROCESSED", mockNotify(orderNo(orderId), TOTAL, "NTF-BUDGET-0001"));
        NailRefundOrder applied = payments.applyRefund(TENANT, orderId, TOTAL, "超限退款",
            "refund-req-budget-0001", NailOrderStateService.OPERATOR_OPERATOR, 7L, null);
        mockProvider.markRefundState(applied.getRefundNo(), "PROCESSING");
        jdbc.update("UPDATE nail_refund_order SET attempt_count = 5, next_attempt_time = NULL WHERE id = ?",
            applied.getId());
        payments.sweepStuckRefunds(20);
        assertEquals("FAILED", jdbc.queryForObject("SELECT status FROM nail_refund_order", String.class));
        assertEquals("PAID", orderField(orderId, "payment_status"));
        assertEquals(1, countWhere("nail_refund_transition", "operation = 'FAIL'"));
        // The terminal row leaves the recovery pool: a further sweep changes nothing.
        int transitions = count("nail_refund_transition");
        payments.sweepStuckRefunds(20);
        assertEquals(transitions, count("nail_refund_transition"));
    }

    @Test
    void settleRefundReplaysIdempotentlyWithoutDoubleMoney() throws Exception {
        long orderId = createOrder("request-refund-replay-0001");
        payments.prepay(TENANT, CONSUMER, orderId, "pay-req-replay-0001");
        assertEquals("PROCESSED", mockNotify(orderNo(orderId), TOTAL, "NTF-RP-0001"));
        NailRefundOrder applied = payments.applyRefund(TENANT, orderId, TOTAL, "重放退款",
            "refund-req-replay-0001", NailOrderStateService.OPERATOR_OPERATOR, 7L, null);
        var first = payments.settleRefund(TENANT, applied, "MOCKRF-x");
        assertEquals("SUCCESS", first.status());
        var second = payments.settleRefund(TENANT, applied, "MOCKRF-x");
        assertTrue(second.replayed(), "markSuccess CAS 打闸：重放结算不得再次推进");
        assertEquals(TOTAL, jdbc.queryForObject("SELECT refunded_amount FROM nail_payment_transaction", Long.class));
        assertEquals(1, countWhere("nail_outbox_event", "event_type = 'REFUND_SUCCEEDED'"));
        assertEquals(2, count("nail_refund_transition")); // APPLY + SETTLE，重放无新增
    }
}
