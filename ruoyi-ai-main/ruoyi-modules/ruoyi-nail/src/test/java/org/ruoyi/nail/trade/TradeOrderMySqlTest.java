package org.ruoyi.nail.trade;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.trade.service.NailOrderStateService;
import org.ruoyi.nail.trade.service.OrderService;
import org.ruoyi.nail.trade.service.QuoteService;

import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.HashSet;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/** High-risk order path: pricing trust, idempotency, confirmation gates and state CAS. */
@Tag("dev")
@EnabledIfSystemProperty(named = "nail.test.mysql", matches = "true")
class TradeOrderMySqlTest extends TradeMySqlTestSupport {

    private long skuId;
    private long designId;
    private long handId;

    @BeforeEach
    void seed() {
        cleanData();
        skuId = seedSku("SKU-T1", 19900L);
        designId = seedDesignVersion(true);
        handId = seedHandVersion();
    }

    private QuoteService.QuoteView quote() {
        return quotes.create(TENANT, CONSUMER, new QuoteService.QuoteRequest(
            List.of(new QuoteService.QuoteLine(skuId, 2))));
    }

    private OrderService.CreatedOrder create(long quoteId, String requestId) {
        return orders.create(TENANT, CONSUMER,
            new OrderService.CreateRequest(quoteId, designId, handId, 8001L), requestId);
    }

    @Test
    void quoteRecomputesPricesFromCatalogAndIgnoresClientAmounts() {
        var view = quote();
        assertEquals(39800L, view.totalAmount());
        assertEquals(1, view.lines().size());
        assertEquals(19900L, view.lines().get(0).unitAmount());
        assertEquals(2, view.lines().get(0).quantity());
    }

    @Test
    void orderCreationIsIdempotentFreezesSnapshotsAndConsumesQuoteOnce() {
        var quote = quote();
        var first = create(quote.quoteId(), "request-create-0001");
        var replay = create(quote.quoteId(), "request-create-0001");
        assertFalse(first.replayed());
        assertTrue(replay.replayed());
        assertEquals(first.view().order().getId(), replay.view().order().getId());
        assertEquals(1, count("nail_order"));
        assertEquals(1, count("nail_order_item"));
        assertEquals(1, count("nail_order_transition"));
        assertEquals("CONSUMED", jdbc.queryForObject("SELECT status FROM nail_quote", String.class));
        assertNotNull(first.view().order().getPriceSnapshot());
        assertNotNull(first.view().order().getDesignSnapshot());
        assertNotNull(first.view().order().getSizeSnapshot());
        assertNotNull(first.view().order().getAddressSnapshot());
        assertEquals(1, count("nail_outbox_event"));
        // Replaying with a spent quote must not resurrect an order.
        assertThrows(NailBusinessException.class, () -> create(quote.quoteId(), "request-create-0002"));
    }

    @Test
    void tamperedCatalogPriceRejectsOrderWithDriftError() {
        var quote = quote();
        jdbc.update("UPDATE nail_product_sku SET price_cent = price_cent * 2 WHERE id = ?", skuId);
        NailBusinessException failure = assertThrows(NailBusinessException.class,
            () -> create(quote.quoteId(), "request-drift-0001"));
        assertEquals("NAIL_TRADE_PRICE_MISMATCH", failure.getErrorCode().getCode());
        assertEquals(0, count("nail_order"));
    }

    @Test
    void unconfirmedDesignOrSizingBlocksOrder() {
        var quote = quotes.create(TENANT, CONSUMER, new QuoteService.QuoteRequest(
            List.of(new QuoteService.QuoteLine(skuId, 1))));
        jdbc.update("""
            UPDATE nail_design_version SET confirmed_time = NULL, culture_review = 'PENDING', craft_review = 'PENDING'
            WHERE id = 6101
            """);
        assertThrows(NailBusinessException.class,
            () -> orders.create(TENANT, CONSUMER, new OrderService.CreateRequest(
                quote.quoteId(), designId, handId, 8001L), "request-confirm-0001"));
        jdbc.update("UPDATE nail_design_version SET confirmed_time = NOW(3), culture_review = 'APPROVE', craft_review = 'APPROVE' WHERE id = 6101");
        assertEquals("PENDING_PAYMENT", create(quote.quoteId(), "request-confirm-0002")
            .view().order().getOrderStatus());
    }

    @Test
    void concurrentCreatesWithSameRequestProduceExactlyOneOrder() throws Exception {
        var quote = quote();
        var executor = Executors.newFixedThreadPool(8);
        try {
            var tasks = java.util.stream.IntStream.range(0, 16)
                .<Callable<OrderService.CreatedOrder>>mapToObj(i -> () -> create(quote.quoteId(), "request-race-0001"))
                .toList();
            Set<Long> ids = new HashSet<>();
            for (var result : executor.invokeAll(tasks)) {
                ids.add(result.get(15, TimeUnit.SECONDS).view().order().getId());
            }
            assertEquals(1, ids.size());
            assertEquals(1, count("nail_order"));
            assertEquals(1, count("nail_order_transition"));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void cancelOnlyAppliesToPendingUnpaidAndReplaysAreSafe() {
        var quote = quote();
        long orderId = create(quote.quoteId(), "request-cancel-0001").view().order().getId();
        var cancelled = orders.cancel(TENANT, CONSUMER, orderId, "request-cancel-0002", "不想买了");
        assertEquals("CANCELLED", cancelled.getOrderStatus());
        var replay = orders.cancel(TENANT, CONSUMER, orderId, "request-cancel-0002", "不想买了");
        assertEquals("CANCELLED", replay.getOrderStatus());
        assertEquals(2, count("nail_order_transition"));
        assertThrows(NailBusinessException.class,
            () -> orders.cancel(TENANT, CONSUMER, orderId, "request-cancel-0003", "again"));
        assertEquals(2, count("nail_order_transition"));
    }

    @Test
    void stateServiceRejectsWrongPreconditionsAndWritesOutbox() {
        var quote = quote();
        long orderId = create(quote.quoteId(), "request-state-0001").view().order().getId();
        assertThrows(NailBusinessException.class, () -> states.apply(TENANT, orderId,
            new NailOrderStateService.Expect("CONFIRMED", null, null, null),
            NailOrderStateService.Change.order("COMPLETED"), "COMPLETE", "request-state-0002", null,
            NailOrderStateService.OPERATOR_SYSTEM, null,
            List.of(new NailOrderStateService.OutboxEvent("ORDER_COMPLETED", String.valueOf(orderId), java.util.Map.of()))));
        assertEquals(1, count("nail_outbox_event")); // only ORDER_CREATED from the setup create()
        var paid = states.markPaid(TENANT, orderId, "request-state-0003");
        assertEquals("PAID", paid.getPaymentStatus());
        assertEquals("CONFIRMED", paid.getOrderStatus());
        assertEquals(2, count("nail_outbox_event"));
        var timeline = orders.timeline(TENANT, orderId);
        assertEquals(2, timeline.size());
        assertEquals("PAID", timeline.get(1).getPaymentTo());
    }
}
