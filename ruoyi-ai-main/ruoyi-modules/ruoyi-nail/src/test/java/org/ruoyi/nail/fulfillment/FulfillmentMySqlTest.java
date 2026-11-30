package org.ruoyi.nail.fulfillment;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.ruoyi.nail.fulfillment.service.FulfillmentService;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;

import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** F10 production/QC/logistics path: QC gate, rework rounds, delivery completion and idempotent events. */
@Tag("dev")
@EnabledIfSystemProperty(named = "nail.test.mysql", matches = "true")
class FulfillmentMySqlTest extends FulfillmentMySqlTestSupport {

    @BeforeEach
    void seed() {
        seedBase();
    }

    @Test
    void qcGateBlocksShippingUntilAPassingInspectionExists() {
        long orderId = acceptedAndStarted("ord-0001");
        long taskId = fulfillment.submitForInspection(TENANT, latestTaskId(orderId), "submit-0001", ARTISAN_USER).getId();
        assertEquals("QUALITY_CHECK", states.require(TENANT, orderId).getFulfillmentStatus());

        // FAIL inspection forces REWORK and blocks shipping.
        var failed = fulfillment.recordInspection(TENANT, taskId,
            List.of(new FulfillmentService.InspectionItem("SIZE", "PASS", null),
                new FulfillmentService.InspectionItem("PATTERN", "FAIL", "花纹偏移")),
            "qc-fail-0001", 1L);
        assertEquals("FAIL", failed.inspection().getResult());
        assertEquals(2, failed.items().size());
        assertEquals("REWORK", states.require(TENANT, orderId).getFulfillmentStatus());
        var shipBlocked = assertThrows(NailBusinessException.class,
            () -> fulfillment.ship(TENANT, orderId, "SF", "SF0001", "ship-early-0001", 1L));
        assertEquals(NailErrorCode.FULFILLMENT_QC_REQUIRED, shipBlocked.getErrorCode());
        assertEquals(0, count("nail_shipment"));

        // Rework round: a second task row, never overwriting round 1.
        var reworkTask = fulfillment.startProduction(TENANT, assignmentIdFor(orderId), "start-rework-0001", ARTISAN_USER);
        assertEquals(2, reworkTask.getRound());
        assertEquals("PRODUCING", reworkTask.getStatus());
        assertEquals(2, count("nail_production_task"));
        assertEquals("PRODUCING", states.require(TENANT, orderId).getFulfillmentStatus());

        fulfillment.submitForInspection(TENANT, reworkTask.getId(), "submit-0002", ARTISAN_USER);
        var passed = fulfillment.recordInspection(TENANT, reworkTask.getId(),
            List.of(new FulfillmentService.InspectionItem("SIZE", "PASS", null),
                new FulfillmentService.InspectionItem("PATTERN", "PASS", null)),
            "qc-pass-0002", 1L);
        assertEquals("PASS", passed.inspection().getResult());
        assertEquals("READY_TO_SHIP", states.require(TENANT, orderId).getFulfillmentStatus());
        assertNull(passed.inspection().getFailReasons());
        assertEquals(1, jdbc.queryForObject(
            "SELECT COUNT(*) FROM nail_outbox_event WHERE event_type = 'QC_PASSED'", Integer.class));

        var shipment = fulfillment.ship(TENANT, orderId, "SF", "SF0001", "ship-0001", 1L);
        assertEquals("SHIPPED", shipment.getStatus());
        assertNotNull(shipment.getAutoConfirmDeadline());
        assertEquals("SHIPPED", states.require(TENANT, orderId).getFulfillmentStatus());
        assertEquals(1, jdbc.queryForObject(
            "SELECT COUNT(*) FROM nail_outbox_event WHERE event_type = 'ORDER_SHIPPED'", Integer.class));

        // One shipment per order: a new ship request is rejected, the same requestId replays.
        assertEquals(shipment.getId(), fulfillment.ship(TENANT, orderId, "SF", "SF0001", "ship-0001", 1L).getId());
        var conflict = assertThrows(NailBusinessException.class,
            () -> fulfillment.ship(TENANT, orderId, "SF", "SF0002", "ship-0002", 1L));
        assertEquals(NailErrorCode.FULFILLMENT_STATE_INVALID, conflict.getErrorCode());
    }

    @Test
    void startProductionRequiresAcceptedAssignmentAndArtisanIdentity() {
        seedArtisan(ARTISAN_ID, ARTISAN_USER, "ACTIVE");
        seedCapacity(ARTISAN_ID, 5, 0);
        long orderId = createPaidOrder("request-ord-0001");
        long assignmentId = assignments.dispatch(TENANT, orderId, ARTISAN_ID, "dispatch-0001", 1L).getId();

        // Production cannot start from a mere OFFER.
        var notAccepted = assertThrows(NailBusinessException.class,
            () -> fulfillment.startProduction(TENANT, assignmentId, "start-early-0001", ARTISAN_USER));
        assertEquals(NailErrorCode.ARTISAN_ASSIGNMENT_STATE_INVALID, notAccepted.getErrorCode());

        assignments.accept(TENANT, assignmentId, "accept-0001", ARTISAN_USER);
        var forbidden = assertThrows(NailBusinessException.class,
            () -> fulfillment.startProduction(TENANT, assignmentId, "start-foreign-0001", 9999L));
        assertEquals(NailErrorCode.ARTISAN_FORBIDDEN, forbidden.getErrorCode());

        var task = fulfillment.startProduction(TENANT, assignmentId, "start-0001", ARTISAN_USER);
        assertEquals("PRODUCING", task.getStatus());
        assertEquals(1, task.getRound());
        // Idempotent restart returns the same task instead of a new round.
        assertEquals(task.getId(), fulfillment.startProduction(TENANT, assignmentId, "start-0002", ARTISAN_USER).getId());
        assertEquals(1, count("nail_production_task"));
        assertEquals("PRODUCING", states.require(TENANT, orderId).getFulfillmentStatus());
    }

    @Test
    void logisticsDeliveredEventCompletesOrderAndDedupesByHash() {
        long orderId = shippedOrder("ord-0001");

        var delivered = fulfillment.recordLogisticsEvent(TENANT, "SF", "SF-ord-0001",
            new Date(), "DELIVERED", "已签收", "hash-0001", "event-0001");
        assertEquals("DELIVERED", delivered.getStatus());
        assertNotNull(delivered.getDeliveredTime());
        var order = states.require(TENANT, orderId);
        assertEquals("RECEIVED", order.getFulfillmentStatus());
        assertEquals("COMPLETED", order.getOrderStatus());
        assertNotNull(order.getCompleteTime());
        assertEquals(1, jdbc.queryForObject(
            "SELECT COUNT(*) FROM nail_logistics_event", Integer.class));
        assertEquals(1, jdbc.queryForObject(
            "SELECT COUNT(*) FROM nail_outbox_event WHERE event_type = 'ORDER_DELIVERED'", Integer.class));

        // Duplicate provider event (same hash): no new row, order unchanged.
        fulfillment.recordLogisticsEvent(TENANT, "SF", "SF-ord-0001",
            new Date(), "DELIVERED", "已签收", "hash-0001", "event-0002");
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM nail_logistics_event", Integer.class));
        assertEquals("RECEIVED", states.require(TENANT, orderId).getFulfillmentStatus());

        // Unknown tracking number is rejected.
        var unknown = assertThrows(NailBusinessException.class,
            () -> fulfillment.recordLogisticsEvent(TENANT, "SF", "SF-UNKNOWN", new Date(), "DELIVERED", null,
                "hash-0002", "event-0003"));
        assertEquals(NailErrorCode.FULFILLMENT_LOGISTICS_INVALID, unknown.getErrorCode());
    }

    @Test
    void manualConfirmReceiveWorksOnlyFromShippedState() {
        long orderId = shippedOrder("ord-0002");

        var received = fulfillment.confirmReceive(TENANT, orderId, "confirm-0001");
        assertEquals("DELIVERED", received.getStatus());
        var order = states.require(TENANT, orderId);
        assertEquals("RECEIVED", order.getFulfillmentStatus());
        assertEquals("COMPLETED", order.getOrderStatus());
        assertNotNull(order.getCompleteTime());

        var again = assertThrows(NailBusinessException.class,
            () -> fulfillment.confirmReceive(TENANT, orderId, "confirm-0002"));
        assertEquals(NailErrorCode.FULFILLMENT_STATE_INVALID, again.getErrorCode());
    }

    @Test
    void taskViewExposesProgressAndInspections() {
        long orderId = acceptedAndStarted("ord-0003");
        long taskId = latestTaskId(orderId);
        fulfillment.submitForInspection(TENANT, taskId, "submit-0003", ARTISAN_USER);
        fulfillment.recordInspection(TENANT, taskId,
            List.of(new FulfillmentService.InspectionItem("SIZE", "PASS", "ok"),
                new FulfillmentService.InspectionItem("PATTERN", "PASS", null)),
            "qc-pass-0003", 1L);

        var view = fulfillment.taskView(TENANT, taskId);
        assertEquals(taskId, view.task().getId());
        assertEquals("READY_TO_SHIP", view.task().getStatus());
        assertEquals(1, view.inspections().size());
        assertEquals(2, view.inspections().get(0).items().size());
    }

    // ---------- 消费者端投射（B1：制作进度 + 物流轨迹） ----------

    @Test
    void consumerViewsAreNullUntilProductionAndDispatchHappen() {
        // 已支付但尚未派单：两个视图都应是 null，前端据此渲染空态而不是报错。
        long orderId = createPaidOrder("request-consumer-empty");

        assertNull(fulfillment.consumerProduction(TENANT, orderId), "未派单不应有制作进度");
        assertNull(fulfillment.consumerShipment(TENANT, orderId), "未发货不应有物流轨迹");
    }

    @Test
    void consumerProductionTracksCurrentRoundAndPreservesFailedInspectionRows() {
        long orderId = acceptedAndStarted("consumer-prod-0001");

        var fresh = fulfillment.consumerProduction(TENANT, orderId);
        assertNotNull(fresh);
        assertEquals(1, fresh.round());
        assertEquals("PRODUCING", fresh.status());
        assertTrue(fresh.progress().isEmpty());
        assertTrue(fresh.inspections().isEmpty());

        // 首轮质检失败：买家应在本轮看到"未通过"，并看到订单进入返工。
        long taskId = latestTaskId(orderId);
        fulfillment.submitForInspection(TENANT, taskId, "submit-consumer-0001", ARTISAN_USER);
        fulfillment.recordInspection(TENANT, taskId,
            List.of(new FulfillmentService.InspectionItem("PATTERN", "FAIL", "花纹偏移")),
            "qc-consumer-0001", 1L);

        var failedRound = fulfillment.consumerProduction(TENANT, orderId);
        assertEquals(1, failedRound.round());
        assertEquals(1, failedRound.inspections().size());
        assertEquals("FAIL", failedRound.inspections().get(0).result());

        // 返工后视图切到第 2 轮（本轮尚未质检，故无质检记录）；
        // 但"返工不覆盖历史"必须仍然成立：轮次表新增一行、第 1 轮质检行保留在库中。
        fulfillment.startProduction(TENANT, assignmentIdFor(orderId), "start-consumer-rework", ARTISAN_USER);

        var rework = fulfillment.consumerProduction(TENANT, orderId);
        assertEquals(2, rework.round());
        assertEquals("PRODUCING", rework.status());
        assertTrue(rework.inspections().isEmpty(), "新一轮尚未质检，不应带出上一轮结果");
        assertEquals(2, count("nail_production_task"), "返工应新增轮次而不是覆盖");
        assertEquals(1, jdbc.queryForObject(
            "SELECT COUNT(*) FROM nail_quality_inspection WHERE round = 1", Integer.class),
            "第 1 轮质检失败记录必须保留");
    }

    @Test
    void consumerShipmentCarriesTrackingAndTimelineAfterDispatch() {
        long orderId = shippedOrder("consumer-ship-0001");

        var shipment = fulfillment.consumerShipment(TENANT, orderId);
        assertNotNull(shipment);
        assertEquals("SF", shipment.carrierCode());
        assertEquals("SF-consumer-ship-0001", shipment.trackingNo());
        assertEquals("SHIPPED", shipment.status());
        assertNotNull(shipment.shippedTime());
        assertNotNull(shipment.autoConfirmDeadline(), "消费者需要看到自动确认期限");
        assertTrue(shipment.events().isEmpty());

        fulfillment.recordLogisticsEvent(TENANT, "SF", "SF-consumer-ship-0001",
            new Date(), "IN_TRANSIT", "已揽收", "hash-consumer-0001", "event-consumer-0001");

        var tracked = fulfillment.consumerShipment(TENANT, orderId);
        assertEquals(1, tracked.events().size());
        assertEquals("IN_TRANSIT", tracked.events().get(0).status());
        assertEquals("已揽收", tracked.events().get(0).description());
        assertNotNull(tracked.events().get(0).eventTime());
    }

    /**
     * 隐私回归防线：消费者投射一旦新增内部标识字段，这里就会失败。
     * 提醒改动者去评估是否真的应该把该字段暴露给买家。
     */
    @Test
    void consumerProjectionsNeverExposeInternalIdentifiers() {
        List<String> forbidden = List.of("tenantId", "artisanId", "assignmentId", "operatorId", "inspectorId",
            "shipRequestId", "requestId", "eventHash", "taskId", "shipmentId", "images", "failReasons",
            "templateVersion", "snapshotJson");
        List<Class<? extends Record>> projections = List.of(
            FulfillmentService.ConsumerShipmentView.class,
            FulfillmentService.LogisticsNodeView.class,
            FulfillmentService.ConsumerProductionView.class,
            FulfillmentService.ConsumerProgressView.class,
            FulfillmentService.ConsumerInspectionView.class);
        for (Class<? extends Record> type : projections) {
            for (var component : type.getRecordComponents()) {
                assertFalse(forbidden.contains(component.getName()),
                    type.getSimpleName() + " 不应向消费者暴露 " + component.getName());
            }
        }
    }

    /** dispatch + accept + start production; returns the order id. */
    private long acceptedAndStarted(String suffix) {
        seedArtisan(ARTISAN_ID, ARTISAN_USER, "ACTIVE");
        seedCapacity(ARTISAN_ID, 5, 0);
        long orderId = createPaidOrder("request-" + suffix);
        long assignmentId = assignments.dispatch(TENANT, orderId, ARTISAN_ID, "dispatch-" + suffix, 1L).getId();
        assignments.accept(TENANT, assignmentId, "accept-" + suffix, ARTISAN_USER);
        fulfillment.startProduction(TENANT, assignmentId, "start-" + suffix, ARTISAN_USER);
        return orderId;
    }

    /** Runs an order all the way to SHIPPED; returns the order id. */
    private long shippedOrder(String suffix) {
        long orderId = acceptedAndStarted(suffix);
        long taskId = fulfillment.submitForInspection(TENANT, latestTaskId(orderId), "submit-" + suffix, ARTISAN_USER).getId();
        fulfillment.recordInspection(TENANT, taskId,
            List.of(new FulfillmentService.InspectionItem("SIZE", "PASS", null),
                new FulfillmentService.InspectionItem("PATTERN", "PASS", null)),
            "qc-" + suffix, 1L);
        fulfillment.ship(TENANT, orderId, "SF", "SF-" + suffix, "ship-" + suffix, 1L);
        return orderId;
    }

    private long assignmentIdFor(long orderId) {
        return jdbc.queryForObject(
            "SELECT id FROM nail_order_assignment WHERE order_id = ? AND status = 'ACCEPTED'", Long.class, orderId);
    }

    private long latestTaskId(long orderId) {
        return jdbc.queryForObject(
            "SELECT id FROM nail_production_task WHERE order_id = ? ORDER BY round DESC LIMIT 1", Long.class, orderId);
    }
}
