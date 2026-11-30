package org.ruoyi.nail.trade.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.fulfillment.sla.NailFulfillmentSlaService;
import org.ruoyi.nail.notification.service.OutboxWriter;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.trade.domain.NailOrder;
import org.ruoyi.nail.trade.domain.NailOrderTransition;
import org.ruoyi.nail.trade.mapper.NailOrderMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Date;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/**
 * The single mutation path for the four orthogonal order state dimensions. Payment, artisan,
 * fulfillment and aftersale domains never update nail_order directly — they call apply().
 * Guarded by optimistic version CAS plus expected-status preconditions; every accepted change
 * appends a transition row and optional outbox events in the same transaction.
 *
 * <p>承诺发货时间不在这四个维度里，但它也是订单列，所以同样只由本服务写：
 * {@link #markPaid} 在支付成功时按当期履约 SLA 写一次快照（首次写入生效、不重算），
 * 人工覆盖走 {@link #overridePromisedShipTime}，并把原因与操作人写进同一份订单审计。
 */
@Service
@RequiredArgsConstructor
public class NailOrderStateService {

    public static final String OPERATOR_CONSUMER = "CONSUMER";
    public static final String OPERATOR_ARTISAN = "ARTISAN";
    public static final String OPERATOR_OPERATOR = "OPERATOR";
    public static final String OPERATOR_SYSTEM = "SYSTEM";
    /** 人工覆盖承诺发货时间的审计操作码。 */
    public static final String OPERATION_PROMISE_OVERRIDE = "PROMISE_SHIP_OVERRIDE";
    /**
     * 覆盖原因的长度上限，等于审计列宽（V052 {@code nail_order_transition.reason VARCHAR(200)}）。
     * 原因会原样拼进买家可见文案，所以不设更低的上限、也不允许超长落库。
     */
    private static final int MAX_PROMISE_OVERRIDE_REASON = 200;

    private final NailOrderMapper orders;
    private final OutboxWriter outbox;
    private final NailFulfillmentSlaService fulfilmentSlas;

    public record Expect(String orderStatus, String paymentStatus, String fulfillmentStatus, String afterSaleStatus) {
        public static Expect of(String orderStatus) { return new Expect(orderStatus, null, null, null); }
    }

    public record Change(String orderStatus, String paymentStatus, String fulfillmentStatus,
        String afterSaleStatus, String cancelReason, boolean complete) {
        public static Change order(String to) { return new Change(to, null, null, null, null, false); }
        public static Change payment(String to) { return new Change(null, to, null, null, null, false); }
        public static Change fulfillment(String to) { return new Change(null, null, to, null, null, false); }
        public static Change afterSale(String to) { return new Change(null, null, null, to, null, false); }
        public static Change cancel(String to, String reason) { return new Change(to, null, null, null, reason, false); }
        public static Change complete(String orderTo) { return new Change(orderTo, null, null, null, null, true); }
    }

    public record OutboxEvent(String eventType, String bizKey, Object payload) {}

    /**
     * Payment success couples payment_status=PAID with order_status=CONFIRMED; callers must not re-derive this.
     * 同一事务里按当期履约 SLA 写下承诺发货时间：写不进去（该租户没承诺、或已有承诺）不是失败，
     * 订单照常进入已支付——看板会把这些订单算作"无承诺"而不是"准时"。
     */
    @Transactional(rollbackFor = Exception.class)
    public NailOrder markPaid(String tenantId, Long orderId, String requestId) {
        NailOrder paid = apply(tenantId, orderId,
            new Expect("PENDING_PAYMENT", "UNPAID", null, null),
            new Change("CONFIRMED", "PAID", null, null, null, false),
            "PAY_SUCCESS", requestId, null, OPERATOR_SYSTEM, null,
            List.of(new OutboxEvent("ORDER_PAID", String.valueOf(orderId), Map.of("orderId", orderId))));
        Date promised = fulfilmentSlas.promisedShipTime(tenantId, new Date());
        if (promised != null && orders.markPromisedShipTime(tenantId, orderId, promised) == 1) {
            paid.setPromisedShipTime(promised);
            paid.setPromisedShipSource("SLA");
        }
        return paid;
    }

    /**
     * 人工覆盖承诺发货时间（管理端）。承诺时间不参与四个状态维度，所以不走 {@link #apply} 的 CAS，
     * 但仍然：必须在订单内、必须带原因、必须留下审计行。同一个 requestId 重放返回当前订单而不重复改写。
     */
    @Transactional(rollbackFor = Exception.class)
    public NailOrder overridePromisedShipTime(String tenantId, Long orderId, Date promisedShipTime, String reason,
        String requestId, Long operatorId) {
        if (promisedShipTime == null || requestId == null || requestId.isBlank()
            || reason == null || reason.isBlank() || reason.length() > MAX_PROMISE_OVERRIDE_REASON
            || operatorId == null) {
            throw new NailBusinessException(NailErrorCode.TRADE_PROMISE_OVERRIDE_INVALID);
        }
        if (orders.findTransition(tenantId, orderId, requestId, OPERATION_PROMISE_OVERRIDE) != null) {
            return require(tenantId, orderId);
        }
        require(tenantId, orderId);
        orders.overridePromisedShipTime(tenantId, orderId, promisedShipTime);
        NailOrderTransition audit = new NailOrderTransition();
        audit.setId(IdWorker.getId());
        audit.setTenantId(tenantId);
        audit.setOrderId(orderId);
        audit.setRequestId(requestId);
        audit.setRequestHash(sha256(requestId + '|' + OPERATION_PROMISE_OVERRIDE + '|' + orderId));
        audit.setOperation(OPERATION_PROMISE_OVERRIDE);
        // 这不是状态变更：四个状态维度的 from/to 全部留空，只记录原因、操作人与时间点。
        audit.setReason(reason);
        audit.setOperatorType(OPERATOR_OPERATOR);
        audit.setOperatorId(operatorId);
        orders.insertTransition(audit);
        return require(tenantId, orderId);
    }

    /**
     * Replays of an accepted (orderId, requestId, operation) return the current order without
     * re-advancing; genuine conflicts throw TRADE_STATE_INVALID.
     */
    @Transactional(rollbackFor = Exception.class)
    public NailOrder apply(String tenantId, Long orderId, Expect expect, Change change, String operation,
        String requestId, String reason, String operatorType, Long operatorId, List<OutboxEvent> events) {
        if (orders.findTransition(tenantId, orderId, requestId, operation) != null) {
            return require(tenantId, orderId);
        }
        NailOrder order = require(tenantId, orderId);
        Map<String, String> expectMap = new HashMap<>();
        putIfNotNull(expectMap, "orderStatus", expect.orderStatus());
        putIfNotNull(expectMap, "paymentStatus", expect.paymentStatus());
        putIfNotNull(expectMap, "fulfillmentStatus", expect.fulfillmentStatus());
        putIfNotNull(expectMap, "afterSaleStatus", expect.afterSaleStatus());
        Map<String, String> changeMap = new HashMap<>();
        putIfNotNull(changeMap, "orderStatus", change.orderStatus());
        putIfNotNull(changeMap, "paymentStatus", change.paymentStatus());
        putIfNotNull(changeMap, "fulfillmentStatus", change.fulfillmentStatus());
        putIfNotNull(changeMap, "afterSaleStatus", change.afterSaleStatus());
        putIfNotNull(changeMap, "cancelReason", change.cancelReason());
        int updated = orders.cas(tenantId, orderId, order.getVersion(), expectMap, changeMap,
            change.complete() ? new Date() : null);
        if (updated != 1) throw new NailBusinessException(NailErrorCode.TRADE_STATE_INVALID);
        orders.insertTransition(transition(tenantId, orderId, order, change, operation, requestId, reason,
            operatorType, operatorId));
        if (events != null) {
            for (OutboxEvent event : events) {
                outbox.append(tenantId, event.eventType(), event.bizKey(), event.payload());
            }
        }
        return require(tenantId, orderId);
    }

    private NailOrderTransition transition(String tenantId, Long orderId, NailOrder before, Change change,
        String operation, String requestId, String reason, String operatorType, Long operatorId) {
        NailOrderTransition t = new NailOrderTransition();
        t.setId(IdWorker.getId());
        t.setTenantId(tenantId);
        t.setOrderId(orderId);
        t.setRequestId(requestId);
        t.setRequestHash(sha256(requestId + '|' + operation + '|' + orderId));
        t.setOperation(operation);
        t.setOrderFrom(before.getOrderStatus());
        t.setOrderTo(change.orderStatus());
        t.setPaymentFrom(before.getPaymentStatus());
        t.setPaymentTo(change.paymentStatus());
        t.setFulfillmentFrom(before.getFulfillmentStatus());
        t.setFulfillmentTo(change.fulfillmentStatus());
        t.setAftersaleFrom(before.getAfterSaleStatus());
        t.setAftersaleTo(change.afterSaleStatus());
        t.setReason(reason);
        t.setOperatorType(operatorType == null ? OPERATOR_SYSTEM : operatorType);
        t.setOperatorId(operatorId);
        return t;
    }

    public NailOrder require(String tenantId, Long orderId) {
        NailOrder order = orders.find(tenantId, orderId);
        if (order == null) throw new NailBusinessException(NailErrorCode.TRADE_ORDER_NOT_FOUND);
        return order;
    }

    private static void putIfNotNull(Map<String, String> target, String key, String value) {
        if (value != null) target.put(key, value);
    }

    static String sha256(String input) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
