package org.ruoyi.nail.consumer.service;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.nail.consumer.dto.ConsumerOrderDetail;
import org.ruoyi.nail.trade.domain.NailOrder;
import org.ruoyi.nail.trade.domain.NailOrderTransition;
import org.ruoyi.nail.trade.service.OrderService;

import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 承诺发货时间对买家的解释文案：无承诺、自动快照、人工覆盖三种口径，
 * 且订单来源码（SLA/MANUAL）与审计 operation 码都不出现在文案里。
 */
@Tag("dev")
class ConsumerOrderPromiseServiceTest {

    private final OrderService orders = mock(OrderService.class);
    private final ConsumerOrderPromiseService service = new ConsumerOrderPromiseService(orders);

    /** 没有承诺时间（未支付，或支付时该租户没有生效承诺）时给出"未承诺"说明，不读审计。 */
    @Test
    void withoutAPromisedTimeTheBuyerIsToldThereIsNoPromiseYet() {
        NailOrder order = order(null, null);

        assertEquals(ConsumerOrderPromiseService.NO_PROMISE_REASON, service.uncoveredReason(order));
        verifyNoInteractions(orders);
    }

    /** 自动快照就是标准承诺本身：没有覆盖/调整，因此不给文案（字段为 null）。 */
    @Test
    void anAutomaticSnapshotNeedsNoExplanation() {
        NailOrder order = order(new Date(1_700_000_000_000L), "SLA");

        assertNull(service.uncoveredReason(order));
        verifyNoInteractions(orders);
    }

    /** 人工覆盖：把审计里的原因翻成买家文案，并带上"已调整"的语境。 */
    @Test
    void manualOverrideIsTranslatedIntoBuyerCopyWithoutInternalCodes() {
        NailOrder order = order(new Date(1_700_000_000_000L), "MANUAL");
        when(orders.timeline("tenant-a", 12L)).thenReturn(List.of(
            transition("PAY_SUCCESS", null),
            transition("PROMISE_SHIP_OVERRIDE", "客户要求延后一周"),
            transition("SHIP", null)));

        String reason = service.uncoveredReason(order);

        assertEquals("商家已调整发货时间：客户要求延后一周", reason);
        assertFalse(reason.contains("MANUAL"));
        assertFalse(reason.contains("PROMISE_SHIP_OVERRIDE"));
        // 只读该订单自己租户下的审计行，客户端无法借本服务扩大范围。
        verify(orders).timeline("tenant-a", 12L);
    }

    /** 多次覆盖取最后一次；审计里没有原因（异常数据）时回退到不含内部信息的兜底文案。 */
    @Test
    void theLatestOverrideWinsAndAMissingReasonFallsBack() {
        NailOrder order = order(new Date(1_700_000_000_000L), "MANUAL");
        when(orders.timeline("tenant-a", 12L)).thenReturn(List.of(
            transition("PROMISE_SHIP_OVERRIDE", "第一次改期"),
            transition("PROMISE_SHIP_OVERRIDE", "第二次改期")));
        assertEquals("商家已调整发货时间：第二次改期", service.uncoveredReason(order));

        when(orders.timeline("tenant-a", 12L)).thenReturn(List.of(
            transition("PROMISE_SHIP_OVERRIDE", "  ")));
        assertEquals(ConsumerOrderPromiseService.ADJUSTED_WITHOUT_REASON, service.uncoveredReason(order));

        when(orders.timeline("tenant-a", 12L)).thenReturn(List.of(transition("PAY_SUCCESS", null)));
        assertEquals(ConsumerOrderPromiseService.ADJUSTED_WITHOUT_REASON, service.uncoveredReason(order));
    }

    /** 详情投影：承诺时间取自订单快照，无承诺时为 null（空态，不是错误）。 */
    @Test
    void theProjectionCarriesTheSnapshotAndTheReason() {
        NailOrder promised = order(new Date(1_700_000_000_000L), "MANUAL");
        ConsumerOrderDetail detail = ConsumerOrderDetail.of(new OrderService.OrderView(promised, List.of()),
            "商家已调整发货时间：改期");
        assertEquals(promised, detail.order());
        assertEquals(promised.getPromisedShipTime(), detail.promisedShipTime());
        assertEquals("商家已调整发货时间：改期", detail.uncoveredReason());

        NailOrder uncovered = order(null, null);
        ConsumerOrderDetail empty = ConsumerOrderDetail.of(new OrderService.OrderView(uncovered, List.of()),
            ConsumerOrderPromiseService.NO_PROMISE_REASON);
        assertNull(empty.promisedShipTime());
        assertEquals(ConsumerOrderPromiseService.NO_PROMISE_REASON, empty.uncoveredReason());
        assertTrue(empty.items().isEmpty());
    }

    private NailOrder order(Date promisedShipTime, String promisedShipSource) {
        NailOrder order = new NailOrder();
        order.setId(12L);
        order.setTenantId("tenant-a");
        order.setConsumerId(9001L);
        order.setPromisedShipTime(promisedShipTime);
        order.setPromisedShipSource(promisedShipSource);
        return order;
    }

    private NailOrderTransition transition(String operation, String reason) {
        NailOrderTransition transition = new NailOrderTransition();
        transition.setOperation(operation);
        transition.setReason(reason);
        return transition;
    }
}