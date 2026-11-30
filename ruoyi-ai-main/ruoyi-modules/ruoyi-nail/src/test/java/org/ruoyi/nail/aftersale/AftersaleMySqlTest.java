package org.ruoyi.nail.aftersale;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.ruoyi.nail.aftersale.domain.NailAfterSale;
import org.ruoyi.nail.aftersale.service.AfterSaleService;
import org.ruoyi.nail.payment.domain.NailRefundOrder;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.trade.service.NailOrderStateService;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * High-risk after-sale paths: idempotent application with frozen rules, unpaid-order rejection,
 * consumer/tenant isolation, reject + evidence-request flow, refund executed through the payment
 * domain, and concurrent apply/resolve races.
 */
@Tag("dev")
@EnabledIfSystemProperty(named = "nail.test.mysql", matches = "true")
class AftersaleMySqlTest extends AftersaleMySqlTestSupport {

    private static final long LINE = 19900L;

    @Test
    void applyIsIdempotentAndFreezesRules() throws Exception {
        long orderId = paidOrder("request-as-0001", "pay-as-0001", "NTF-AS-0001");
        markReceived(orderId, "ship-as-0001", "receive-as-0001");
        long orderItemId = firstOrderItemId(orderId);
        var first = aftersales.apply(TENANT, CONSUMER, orderId, "PART_REFUND", "断裂了一只",
            List.of(new AfterSaleService.ApplyItem(orderItemId, 1, LINE)), "as-apply-0001");
        assertEquals("APPLIED", first.getStatus());
        assertEquals("V1", first.getRulesVersion());
        assertEquals(LINE, first.getExpectedAmount());
        assertEquals(CONSUMER, first.getConsumerId());
        assertEquals("APPLIED", orderField(orderId, "after_sale_status"));
        assertEquals(1, countWhere("nail_after_sale_item", "after_sale_id = " + first.getId()));
        assertEquals(1, countWhere("nail_outbox_event", "event_type = 'AFTERSALE_APPLIED'"));

        // Same request id replays to the original case even after the payment state moved on.
        states.apply(TENANT, orderId,
            new NailOrderStateService.Expect(null, "PAID", null, null),
            NailOrderStateService.Change.payment("REFUNDING"),
            "FIXTURE_PAYMENT_CHANGE", "fixture-pay-0001", null, NailOrderStateService.OPERATOR_SYSTEM, null, List.of());
        var replay = aftersales.apply(TENANT, CONSUMER, orderId, "PART_REFUND", "断裂了一只",
            List.of(new AfterSaleService.ApplyItem(orderItemId, 1, LINE)), "as-apply-0001");
        assertEquals(first.getId(), replay.getId());
        assertEquals(1, count("nail_after_sale"));

        // A different request id cannot open a second case on the same order.
        NailBusinessException second = assertThrows(NailBusinessException.class, () -> aftersales.apply(TENANT,
            CONSUMER, orderId, "PART_REFUND", "再次申请",
            List.of(new AfterSaleService.ApplyItem(orderItemId, 1, LINE)), "as-apply-0001b"));
        assertEquals("NAIL_AFTERSALE_NOT_ALLOWED", second.getErrorCode().getCode());
        assertEquals(1, count("nail_after_sale"));
    }

    @Test
    void applyNotAllowedForUnpaidOrders() {
        // PENDING_PAYMENT + UNPAID + UNASSIGNED.
        long pendingOrderId = createOrder("request-as-0002a");
        NailBusinessException pending = assertThrows(NailBusinessException.class, () -> aftersales.apply(TENANT,
            CONSUMER, pendingOrderId, "FULL_REFUND", "未支付就申请", List.of(), "as-apply-0002a"));
        assertEquals("NAIL_AFTERSALE_NOT_ALLOWED", pending.getErrorCode().getCode());

        // CONFIRMED + UNPAID + SHIPPED, fabricated through the sanctioned state service only.
        long orderId = createOrder("request-as-0002b");
        states.apply(TENANT, orderId,
            new NailOrderStateService.Expect("PENDING_PAYMENT", null, null, null),
            NailOrderStateService.Change.order("CONFIRMED"),
            "FIXTURE_CONFIRM", "fixture-confirm-0002", null, NailOrderStateService.OPERATOR_SYSTEM, null, List.of());
        markShipped(orderId, "fixture-ship-0002");
        NailBusinessException unpaid = assertThrows(NailBusinessException.class, () -> aftersales.apply(TENANT,
            CONSUMER, orderId, "FULL_REFUND", "未支付就申请", List.of(), "as-apply-0002b"));
        assertEquals("NAIL_AFTERSALE_NOT_ALLOWED", unpaid.getErrorCode().getCode());
        assertEquals("NONE", orderField(orderId, "after_sale_status"));
        assertEquals(0, count("nail_after_sale"));
        assertEquals(0, count("nail_after_sale_item"));
    }

    @Test
    void crossConsumerAndCrossTenantDenied() throws Exception {
        long orderId = paidOrder("request-as-0003", "pay-as-0003", "NTF-AS-0003");
        markShipped(orderId, "ship-as-0003");
        long orderItemId = firstOrderItemId(orderId);
        var sale = aftersales.apply(TENANT, CONSUMER, orderId, "PART_REFUND", "掉漆",
            List.of(new AfterSaleService.ApplyItem(orderItemId, 1, LINE)), "as-apply-0003");

        // Consumer 9002 cannot apply, read, list or attach evidence on consumer 9001's case.
        NailBusinessException applyDenied = assertThrows(NailBusinessException.class, () -> aftersales.apply(TENANT,
            9002L, orderId, "PART_REFUND", "他人申请",
            List.of(new AfterSaleService.ApplyItem(orderItemId, 1, LINE)), "as-apply-0003b"));
        assertEquals("NAIL_AFTERSALE_NOT_OWNER", applyDenied.getErrorCode().getCode());
        NailBusinessException detailDenied = assertThrows(NailBusinessException.class,
            () -> aftersales.detailForConsumer(TENANT, 9002L, sale.getId()));
        assertEquals("NAIL_AFTERSALE_NOT_OWNER", detailDenied.getErrorCode().getCode());
        NailBusinessException evidenceDenied = assertThrows(NailBusinessException.class,
            () -> aftersales.addEvidence(TENANT, 9002L, sale.getId(), "evidence/x.jpg", "image/jpeg", "as-ev-0003b"));
        assertEquals("NAIL_AFTERSALE_NOT_OWNER", evidenceDenied.getErrorCode().getCode());
        assertTrue(aftersales.listMine(TENANT, 9002L, 10).isEmpty());
        assertEquals(1, aftersales.listMine(TENANT, CONSUMER, 10).size());

        // Cross-tenant access is a 404, not a 403.
        NailBusinessException tenantBApply = assertThrows(NailBusinessException.class, () -> aftersales.apply("tenant-b",
            CONSUMER, orderId, "PART_REFUND", "跨租户申请",
            List.of(new AfterSaleService.ApplyItem(orderItemId, 1, LINE)), "as-apply-0003c"));
        assertEquals("NAIL_AFTERSALE_NOT_FOUND", tenantBApply.getErrorCode().getCode());
        NailBusinessException tenantBDetail = assertThrows(NailBusinessException.class,
            () -> aftersales.detail("tenant-b", sale.getId()));
        assertEquals("NAIL_AFTERSALE_NOT_FOUND", tenantBDetail.getErrorCode().getCode());
        assertTrue(aftersales.listMine("tenant-b", CONSUMER, 10).isEmpty());
    }

    @Test
    void rejectFlowAdvancesCaseAndOrderAndEmitsEvent() throws Exception {
        long orderId = paidOrder("request-as-0004", "pay-as-0004", "NTF-AS-0004");
        markShipped(orderId, "ship-as-0004");
        long orderItemId = firstOrderItemId(orderId);
        var sale = aftersales.apply(TENANT, CONSUMER, orderId, "REDO", "做工瑕疵",
            List.of(new AfterSaleService.ApplyItem(orderItemId, 1, 0L)), "as-apply-0004");

        var detail = aftersales.decide(TENANT, sale.getId(), "as-decide-0004", 7L, "REJECT", "不符合重做条件");
        assertEquals("REJECTED", detail.afterSale().getStatus());
        assertEquals("REJECTED", orderField(orderId, "after_sale_status"));
        assertEquals(1, countWhere("nail_outbox_event", "event_type = 'AFTERSALE_REJECTED'"));
        assertEquals(1, count("nail_after_sale_action"));

        // A different request id cannot re-decide a rejected case.
        NailBusinessException again = assertThrows(NailBusinessException.class, () -> aftersales.decide(TENANT,
            sale.getId(), "as-decide-0004b", 7L, "APPROVE", null));
        assertEquals("NAIL_AFTERSALE_STATE_INVALID", again.getErrorCode().getCode());
        // The original request id replays without a second action row.
        var replayed = aftersales.decide(TENANT, sale.getId(), "as-decide-0004", 7L, "REJECT", "不符合重做条件");
        assertEquals("REJECTED", replayed.afterSale().getStatus());
        assertEquals(1, count("nail_after_sale_action"));
        // A closed case cannot take evidence.
        NailBusinessException evidence = assertThrows(NailBusinessException.class,
            () -> aftersales.addEvidence(TENANT, CONSUMER, sale.getId(), "evidence/late.jpg", "image/jpeg",
                "as-ev-0004"));
        assertEquals("NAIL_AFTERSALE_STATE_INVALID", evidence.getErrorCode().getCode());
    }

    @Test
    void evidenceRequestThenRefundFromWaitingCustomer() throws Exception {
        long orderId = paidOrder("request-as-0005", "pay-as-0005", "NTF-AS-0005");
        markShipped(orderId, "ship-as-0005");
        long orderItemId = firstOrderItemId(orderId);
        var sale = aftersales.apply(TENANT, CONSUMER, orderId, "PART_REFUND", "少了一只",
            List.of(new AfterSaleService.ApplyItem(orderItemId, 1, LINE)), "as-apply-0005");

        aftersales.addEvidence(TENANT, CONSUMER, sale.getId(), "evidence/2026/09/box.jpg", "image/jpeg", "as-ev-0005");
        assertEquals(1, count("nail_after_sale_evidence"));
        assertEquals("evidence/2026/09/box.jpg",
            jdbc.queryForObject("SELECT file_key FROM nail_after_sale_evidence", String.class));

        var processing = aftersales.decide(TENANT, sale.getId(), "as-decide-0005", 7L, "APPROVE", null);
        assertEquals("PROCESSING", processing.afterSale().getStatus());
        assertEquals("PROCESSING", orderField(orderId, "after_sale_status"));

        var waiting = aftersales.requestEvidence(TENANT, sale.getId(), "as-evreq-0005", 7L, "请补充开箱视频");
        assertEquals("WAITING_CUSTOMER", waiting.afterSale().getStatus());
        assertEquals("WAITING_CUSTOMER", orderField(orderId, "after_sale_status"));

        var resolved = aftersales.resolveWithRefund(TENANT, sale.getId(), LINE, "as-resolve-0005", 7L,
            "ARTISAN", "工匠责任，部分退款");
        assertEquals("RESOLVED", resolved.afterSale().getStatus());
        assertEquals("RESOLVED", orderField(orderId, "after_sale_status"));
        assertEquals("PART_REFUNDED", orderField(orderId, "payment_status"));
        assertEquals("CONFIRMED", orderField(orderId, "order_status"));
        assertEquals(1, count("nail_refund_order"));
        assertEquals(1, countWhere("nail_outbox_event", "event_type = 'AFTERSALE_RESOLVED'"));
    }

    @Test
    void resolveWithRefundMovesMoneyThroughPaymentDomain() throws Exception {
        long orderId = paidOrder("request-as-0006", "pay-as-0006", "NTF-AS-0006");
        markShipped(orderId, "ship-as-0006");
        var sale = aftersales.apply(TENANT, CONSUMER, orderId, "FULL_REFUND", "整单退货", List.of(), "as-apply-0006");
        assertEquals(TOTAL, sale.getExpectedAmount());
        aftersales.decide(TENANT, sale.getId(), "as-decide-0006", 7L, "APPROVE", null);

        var resolved = aftersales.resolveWithRefund(TENANT, sale.getId(), TOTAL, "as-resolve-0006", 7L,
            "LOGISTICS", "运输损坏全退");
        assertEquals("RESOLVED", resolved.afterSale().getStatus());
        assertEquals("REFUNDED", orderField(orderId, "payment_status"));
        assertEquals("CLOSED", orderField(orderId, "order_status"));
        assertEquals("RESOLVED", orderField(orderId, "after_sale_status"));
        assertEquals("SUCCESS", jdbc.queryForObject("SELECT status FROM nail_refund_order", String.class));
        assertEquals(TOTAL, jdbc.queryForObject("SELECT amount FROM nail_refund_order", Long.class));
        assertEquals(TOTAL, jdbc.queryForObject("SELECT refunded_amount FROM nail_payment_transaction", Long.class));
        assertEquals(1, count("nail_refund_order"));
        assertEquals(1, count("nail_responsibility_decision"));
        assertEquals("REFUND", jdbc.queryForObject("SELECT decision FROM nail_responsibility_decision", String.class));
        assertEquals(1, countWhere("nail_outbox_event", "event_type = 'AFTERSALE_RESOLVED'"));
        assertEquals(1, countWhere("nail_outbox_event", "event_type = 'REFUND_SUCCEEDED'"));

        // Same request id replays: no second refund, decision or event.
        var replayed = aftersales.resolveWithRefund(TENANT, sale.getId(), TOTAL, "as-resolve-0006", 7L,
            "LOGISTICS", "运输损坏全退");
        assertEquals(sale.getId(), replayed.afterSale().getId());
        assertEquals(1, count("nail_refund_order"));
        assertEquals(1, count("nail_responsibility_decision"));
        assertEquals(1, countWhere("nail_outbox_event", "event_type = 'AFTERSALE_RESOLVED'"));
    }

    @Test
    void concurrentResolveRefundOnlyOneRefundRow() throws Exception {
        long orderId = paidOrder("request-as-0007", "pay-as-0007", "NTF-AS-0007");
        markShipped(orderId, "ship-as-0007");
        var sale = aftersales.apply(TENANT, CONSUMER, orderId, "FULL_REFUND", "整单退货", List.of(), "as-apply-0007");
        aftersales.decide(TENANT, sale.getId(), "as-decide-0007", 7L, "APPROVE", null);

        var executor = Executors.newFixedThreadPool(6);
        try {
            var tasks = IntStream.range(0, 6)
                .<Callable<AfterSaleService.AfterSaleDetail>>mapToObj(
                    i -> () -> aftersales.resolveWithRefund(TENANT, sale.getId(), TOTAL, "as-resolve-0007", 7L,
                        "PLATFORM", "并发退款"))
                .toList();
            for (var result : executor.invokeAll(tasks)) {
                // Saga 语义：决策受理（tx1）先于退款结算（tx2）提交——恰好一次决策的赢家返回 RESOLVED；
                // 竞速落败者在重放读时可能看到结算前的 PROCESSING（资金确认前不标记办结，属更安全行为）。
                String status = result.get(30, TimeUnit.SECONDS).afterSale().getStatus();
                assertTrue("RESOLVED".equals(status) || "PROCESSING".equals(status),
                    "败者返回 PROCESSING、胜者返回 RESOLVED，实际 " + status);
            }
        } finally {
            executor.shutdownNow();
        }
        // 收敛断言：所有线程完成后，售后必须已收口，且资金事实恰好一次。
        assertEquals("RESOLVED", aftersales.detail(TENANT, sale.getId()).afterSale().getStatus());
        assertEquals(1, count("nail_refund_order"));
        assertEquals(1, count("nail_responsibility_decision"));
        assertEquals("REFUNDED", orderField(orderId, "payment_status"));
        assertEquals("CLOSED", orderField(orderId, "order_status"));
        assertEquals(1, countWhere("nail_outbox_event", "event_type = 'AFTERSALE_RESOLVED'"));
    }

    @Test
    void concurrentApplyOnlyOneWins() throws Exception {
        long orderId = paidOrder("request-as-0008", "pay-as-0008", "NTF-AS-0008");
        markShipped(orderId, "ship-as-0008");
        long orderItemId = firstOrderItemId(orderId);

        var executor = Executors.newFixedThreadPool(8);
        Set<Long> caseIds = new HashSet<>();
        try {
            var tasks = IntStream.range(0, 8)
                .<Callable<NailAfterSale>>mapToObj(
                    i -> () -> aftersales.apply(TENANT, CONSUMER, orderId, "PART_REFUND", "并发申请",
                        List.of(new AfterSaleService.ApplyItem(orderItemId, 1, LINE)), "as-apply-race-0008"))
                .toList();
            for (var result : executor.invokeAll(tasks)) {
                caseIds.add(result.get(30, TimeUnit.SECONDS).getId());
            }
        } finally {
            executor.shutdownNow();
        }
        assertEquals(1, caseIds.size());
        assertEquals(1, count("nail_after_sale"));
        assertEquals(1, countWhere("nail_after_sale_item", "order_item_id = " + orderItemId));
        assertEquals(1, countWhere("nail_order_transition", "operation = 'AFTERSALE_APPLY'"));
        assertEquals(1, countWhere("nail_outbox_event", "event_type = 'AFTERSALE_APPLIED'"));
        assertEquals("APPLIED", orderField(orderId, "after_sale_status"));
    }

    @Test
    void definitiveRefundRejectionLeavesCaseProcessingAndFreshRetrySucceeds() throws Exception {
        mockProvider.armDefinitiveFailure(1);
        try {
            long orderId = paidOrder("request-as-0011", "pay-as-0011", "NTF-AS-0011");
            markShipped(orderId, "ship-as-0011");
            var sale = aftersales.apply(TENANT, CONSUMER, orderId, "FULL_REFUND", "整单退货", List.of(), "as-apply-0011");
            aftersales.decide(TENANT, sale.getId(), "as-decide-0011", 7L, "APPROVE", null);
            long total = jdbc.queryForObject("SELECT total_amount FROM nail_order WHERE id = ?", Long.class, orderId);
            NailBusinessException rejected = assertThrows(NailBusinessException.class,
                () -> aftersales.resolveWithRefund(TENANT, sale.getId(), total, "as-resolve-0011", 7L,
                    "LOGISTICS", "渠道拒绝退款"));
            assertEquals("NAIL_PAYMENT_PROVIDER_UNAVAILABLE", rejected.getErrorCode().getCode());
            // 渠道明确拒绝：退款行 FAILED 留痕、订单资金态回退、售后保持 PROCESSING 等待人工重试。
            assertEquals("PROCESSING", jdbc.queryForObject(
                "SELECT status FROM nail_after_sale WHERE id = ?", String.class, sale.getId()));
            assertEquals("FAILED", jdbc.queryForObject("SELECT status FROM nail_refund_order", String.class));
            assertEquals("PAID", orderField(orderId, "payment_status"));
            // 新 requestId 重试：旧 FAILED 行留痕，新退款行端到端结算并自动办结售后。
            var resolved = aftersales.resolveWithRefund(TENANT, sale.getId(), total, "as-resolve-0011b", 7L,
                "LOGISTICS", "重试退款");
            assertEquals("RESOLVED", resolved.afterSale().getStatus());
            assertEquals("REFUNDED", orderField(orderId, "payment_status"));
            assertEquals(1, countWhere("nail_outbox_event", "event_type = 'AFTERSALE_RESOLVED'"));
            assertEquals(2, count("nail_refund_order"));
            assertEquals(2, count("nail_responsibility_decision"));
        } finally {
            mockProvider.armDefinitiveFailure(0);
        }
    }

    @Test
    void crashWindowBetweenApplyAndSubmitConvergesViaSweep() throws Exception {
        long orderId = paidOrder("request-as-0012", "pay-as-0012", "NTF-AS-0012");
        markShipped(orderId, "ship-as-0012");
        var sale = aftersales.apply(TENANT, CONSUMER, orderId, "FULL_REFUND", "整单退货", List.of(), "as-apply-0012");
        aftersales.decide(TENANT, sale.getId(), "as-decide-0012", 7L, "APPROVE", null);
        long total = jdbc.queryForObject("SELECT total_amount FROM nail_order WHERE id = ?", Long.class, orderId);
        // 模拟崩溃窗口：决策受理（APPLY 事务）已提交、渠道提交尚未发生——调度器必须查单收敛。
        NailRefundOrder applied = payments.applyRefund(TENANT, orderId, total, "售后退款:" + sale.getId(),
            "as-resolve-0012", NailOrderStateService.OPERATOR_OPERATOR, 7L, sale.getId());
        jdbc.update("UPDATE nail_refund_order SET next_attempt_time = NULL WHERE id = ?", applied.getId());
        assertEquals(1, payments.sweepStuckRefunds(20));
        assertEquals("SUCCESS", jdbc.queryForObject("SELECT status FROM nail_refund_order", String.class));
        assertEquals("REFUNDED", orderField(orderId, "payment_status"));
        assertEquals("CLOSED", orderField(orderId, "order_status"));
        assertEquals("RESOLVED", jdbc.queryForObject(
            "SELECT status FROM nail_after_sale WHERE id = ?", String.class, sale.getId()));
        assertEquals(1, countWhere("nail_outbox_event", "event_type = 'REFUND_SUCCEEDED'"));
        assertEquals(1, countWhere("nail_outbox_event", "event_type = 'AFTERSALE_RESOLVED'"));
    }

    @Test
    void settlementSurvivesAfterSaleClosureFailure() throws Exception {
        long orderId = paidOrder("request-as-0013", "pay-as-0013", "NTF-AS-0013");
        markShipped(orderId, "ship-as-0013");
        var sale = aftersales.apply(TENANT, CONSUMER, orderId, "FULL_REFUND", "整单退货", List.of(), "as-apply-0013");
        aftersales.decide(TENANT, sale.getId(), "as-decide-0013", 7L, "APPROVE", null);
        long total = jdbc.queryForObject("SELECT total_amount FROM nail_order WHERE id = ?", Long.class, orderId);
        NailRefundOrder applied = payments.applyRefund(TENANT, orderId, total, "售后退款:" + sale.getId(),
            "as-resolve-0013", NailOrderStateService.OPERATOR_OPERATOR, 7L, sale.getId());
        // 注入不一致：订单 after_sale 维度已被并发推进到 RESOLVED，而售后表仍是 PROCESSING——
        // listener 的 casStatus 会成功但 states.apply Expect(afterSale=PROCESSING) 必然失败。
        jdbc.update("UPDATE nail_order SET after_sale_status = 'RESOLVED' WHERE id = ?", orderId);
        // 结算必须不被连坐：渠道钱已退，markSuccess/addRefundedAmount/订单资金态照常落定。
        var settled = payments.settleRefund(TENANT, applied, "MOCKRF-survive");
        assertEquals("SUCCESS", settled.status());
        assertEquals("REFUNDED", orderField(orderId, "payment_status"));
        assertEquals(total, jdbc.queryForObject("SELECT refunded_amount FROM nail_payment_transaction", Long.class));
        // 补偿事务语义：收口失败（订单维度不一致）→ 售后表回滚自洽停 PROCESSING，等人工办结；
        // 钱不会被回滚，退款行 SUCCESS。
        assertEquals("PROCESSING", jdbc.queryForObject(
            "SELECT status FROM nail_after_sale WHERE id = ?", String.class, sale.getId()));
    }

    @Test
    void directRefundBlockedWhileAfterSaleOpen() throws Exception {
        long orderId = paidOrder("request-as-0014", "pay-as-0014", "NTF-AS-0014");
        markShipped(orderId, "ship-as-0014");
        var sale = aftersales.apply(TENANT, CONSUMER, orderId, "FULL_REFUND", "整单退货", List.of(), "as-apply-0014");
        long total = jdbc.queryForObject("SELECT total_amount FROM nail_order WHERE id = ?", Long.class, orderId);
        NailBusinessException blocked = assertThrows(NailBusinessException.class,
            () -> payments.createRefund(TENANT, orderId, total, "绕过售后直接退款", "refund-req-0014", 7L));
        assertEquals("NAIL_PAYMENT_AFTERSALE_OPEN", blocked.getErrorCode().getCode());
        assertEquals(0, count("nail_refund_order"));
        assertEquals("PAID", orderField(orderId, "payment_status"));
        // 售后流程办结后（RESOLVED 不再算未结），直接退款恢复可用。
        aftersales.decide(TENANT, sale.getId(), "as-decide-0014", 7L, "REJECT", null);
        aftersales.close(TENANT, sale.getId(), "as-close-0014", 7L);
        var refunded = payments.createRefund(TENANT, orderId, total, "拒绝后直接退款", "refund-req-0014b", 7L);
        assertEquals("SUCCESS", refunded.status());
    }
}
