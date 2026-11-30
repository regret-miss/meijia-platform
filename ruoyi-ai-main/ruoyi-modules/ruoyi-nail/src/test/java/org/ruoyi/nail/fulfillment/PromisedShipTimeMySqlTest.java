package org.ruoyi.nail.fulfillment;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.nail.fulfillment.sla.NailFulfillmentSla;
import org.ruoyi.nail.fulfillment.sla.NailFulfillmentSlaService;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.trade.domain.NailOrder;

import java.util.Date;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 承诺发货日期（V065）：支付成功时按当期履约 SLA 写一次快照，人工覆盖必须带原因并留审计，
 * 没有承诺的订单保持 NULL（看板把它们算作"无承诺"，不计入准时发货率分母）。
 */
@Tag("dev")
@EnabledIfSystemProperty(named = "nail.test.mysql", matches = "true")
class PromisedShipTimeMySqlTest extends FulfillmentMySqlTestSupport {

    private static final long DAY_MILLIS = TimeUnit.DAYS.toMillis(1);

    @BeforeEach
    void seed() {
        seedBase();
    }

    /** 支付成功 = 快照写入：承诺天数从支付时刻起算，来源标记 SLA。 */
    @Test
    void paymentSuccessSnapshotsThePromiseFromTheEffectiveRule() {
        fulfillmentSlas.create(TENANT, 7L, new NailFulfillmentSlaService.Command(3, true, null, "首版承诺"));
        long orderId = createPaidOrder("promise-0001");

        NailOrder order = states.require(TENANT, orderId);
        assertEquals("SLA", order.getPromisedShipSource());
        assertNotNull(order.getPromisedShipTime());
        long delta = order.getPromisedShipTime().getTime() - order.getCreateTime().getTime();
        // 3 天（允许几秒的写入间隔），说明起算点是支付时刻而不是订单创建时刻的另一天。
        assertTrue(Math.abs(delta - 3 * DAY_MILLIS) < TimeUnit.MINUTES.toMillis(5), "承诺时间应约为支付后 3 天");
    }

    @Test
    void withoutAnEffectiveRuleTheSnapshotStaysEmpty() {
        long orderId = createPaidOrder("promise-0002");
        assertNull(states.require(TENANT, orderId).getPromisedShipTime());
        assertNull(states.require(TENANT, orderId).getPromisedShipSource());
        // 停用与未生效的承诺都不算"生效"，因此不产生承诺时间。
        fulfillmentSlas.create(TENANT, 7L, new NailFulfillmentSlaService.Command(3, false, null, "停用"));
        fulfillmentSlas.create(TENANT, 7L, new NailFulfillmentSlaService.Command(5, true,
            new Date(System.currentTimeMillis() + TimeUnit.HOURS.toMillis(1)), "未生效"));
        assertNull(fulfillmentSlas.effective(TENANT));
        assertNull(fulfillmentSlas.promisedShipTime(TENANT, new Date()));

        assertEquals(2, fulfillmentSlas.list(TENANT, new PageQuery(50, 1)).getRows().size());
    }

    /** 快照不可重算：规则改小了天数，已付款订单的承诺时间不动。 */
    @Test
    void changingTheRuleDoesNotRewriteExistingSnapshots() {
        fulfillmentSlas.create(TENANT, 7L, new NailFulfillmentSlaService.Command(10, true, null, "宽松"));
        long orderId = createPaidOrder("promise-0003");
        Date before = states.require(TENANT, orderId).getPromisedShipTime();

        fulfillmentSlas.create(TENANT, 7L, new NailFulfillmentSlaService.Command(1, true, null, "收紧"));
        assertEquals(1, fulfillmentSlas.effective(TENANT).getPromiseDays().intValue());
        assertEquals(before, states.require(TENANT, orderId).getPromisedShipTime());
        // 新订单按新规则快照。
        long tighter = createPaidOrder("promise-0004");
        assertTrue(states.require(TENANT, tighter).getPromisedShipTime().getTime() < before.getTime());
    }

    @Test
    void manualOverrideRequiresAReasonAndLeavesAnAuditRow() {
        long orderId = createPaidOrder("promise-0005");
        // 秒级精度：DATETIME(3) 往返时毫秒可能被四舍五入，断言用秒对齐的值。
        Date promised = new Date((System.currentTimeMillis() / 1000) * 1000 + 5 * DAY_MILLIS);

        assertEquals("NAIL_TRADE_PROMISE_OVERRIDE_INVALID", codeOf(() ->
            states.overridePromisedShipTime(TENANT, orderId, promised, "  ", "ovr-0001", 7L)));
        assertEquals("NAIL_TRADE_PROMISE_OVERRIDE_INVALID", codeOf(() ->
            states.overridePromisedShipTime(TENANT, orderId, null, "客户要求延后", "ovr-0001", 7L)));
        assertEquals("NAIL_TRADE_PROMISE_OVERRIDE_INVALID", codeOf(() ->
            states.overridePromisedShipTime(TENANT, orderId, promised, "客户要求延后", "ovr-0001", null)));
        assertEquals(0, countWhere("nail_order_transition", "operation = 'PROMISE_SHIP_OVERRIDE'"));
        assertNull(states.require(TENANT, orderId).getPromisedShipTime());

        NailOrder overridden = states.overridePromisedShipTime(TENANT, orderId, promised, "客户要求延后一周",
            "ovr-0001", 7L);
        assertEquals("MANUAL", overridden.getPromisedShipSource());
        assertEquals(promised, overridden.getPromisedShipTime());
        assertEquals(1, countWhere("nail_order_transition", "operation = 'PROMISE_SHIP_OVERRIDE'"));
        assertEquals("客户要求延后一周", jdbc.queryForObject(
            "SELECT reason FROM nail_order_transition WHERE operation = 'PROMISE_SHIP_OVERRIDE'", String.class));
        assertEquals(7L, jdbc.queryForObject(
            "SELECT operator_id FROM nail_order_transition WHERE operation = 'PROMISE_SHIP_OVERRIDE'", Long.class));

        // 同一 requestId 重放不重复改写：审计行仍是一条，时间点保持第一次的值。
        Date later = new Date(System.currentTimeMillis() + 9 * DAY_MILLIS);
        assertEquals(promised, states.overridePromisedShipTime(TENANT, orderId, later, "重复请求", "ovr-0001", 7L)
            .getPromisedShipTime());
        assertEquals(1, countWhere("nail_order_transition", "operation = 'PROMISE_SHIP_OVERRIDE'"));
    }

    /**
     * 覆盖原因的长度口径 = 审计列宽（V052 {@code nail_order_transition.reason VARCHAR(200)}）：
     * 超长必须在落库前被拒（不留审计行），正好 200 字必须能存下并原样保留。
     */
    @Test
    void overrideReasonLengthIsCappedAtTheAuditColumnWidth() {
        long orderId = createPaidOrder("promise-0006");
        Date promised = new Date((System.currentTimeMillis() / 1000) * 1000 + 5 * DAY_MILLIS);

        assertEquals("NAIL_TRADE_PROMISE_OVERRIDE_INVALID", codeOf(() -> states.overridePromisedShipTime(
            TENANT, orderId, promised, "长".repeat(201), "ovr-0002", 7L)));
        assertEquals(0, countWhere("nail_order_transition", "operation = 'PROMISE_SHIP_OVERRIDE'"));
        assertNull(states.require(TENANT, orderId).getPromisedShipTime());

        String boundary = "长".repeat(200);
        NailOrder overridden = states.overridePromisedShipTime(TENANT, orderId, promised, boundary, "ovr-0003", 7L);
        assertEquals("MANUAL", overridden.getPromisedShipSource());
        assertEquals(boundary, jdbc.queryForObject(
            "SELECT reason FROM nail_order_transition WHERE request_id = ? AND operation = 'PROMISE_SHIP_OVERRIDE'",
            String.class, "ovr-0003"));
    }

    @Test
    void slaCrudValidatesInputAndIsolatesTenants() {
        NailFulfillmentSla created = fulfillmentSlas.create(TENANT, 7L,
            new NailFulfillmentSlaService.Command(7, null, null, "  "));
        assertEquals(7, created.getPromiseDays().intValue());
        assertEquals(1, created.getEnabled().intValue());
        assertEquals(7L, created.getCreateBy());
        assertNull(created.getRemark());
        assertEquals(7, fulfillmentSlas.effective(TENANT).getPromiseDays().intValue());

        NailFulfillmentSla updated = fulfillmentSlas.update(TENANT, 9L, created.getId(),
            new NailFulfillmentSlaService.Command(14, false, null, "停用观察"));
        assertEquals(14, updated.getPromiseDays().intValue());
        assertEquals(0, updated.getEnabled().intValue());
        assertEquals(9L, updated.getUpdateBy());
        assertNull(fulfillmentSlas.effective(TENANT));
        assertNull(fulfillmentSlas.effective("tenant-b"));

        assertEquals("NAIL_FULFILLMENT_SLA_INVALID", codeOf(() -> fulfillmentSlas.create(TENANT, 7L,
            new NailFulfillmentSlaService.Command(null, null, null, null))));
        assertEquals("NAIL_FULFILLMENT_SLA_INVALID", codeOf(() -> fulfillmentSlas.create(TENANT, 7L,
            new NailFulfillmentSlaService.Command(0, null, null, null))));
        assertEquals("NAIL_FULFILLMENT_SLA_INVALID", codeOf(() -> fulfillmentSlas.create(TENANT, 7L,
            new NailFulfillmentSlaService.Command(91, null, null, null))));
        assertEquals("NAIL_FULFILLMENT_SLA_NOT_FOUND", codeOf(() -> fulfillmentSlas.update(TENANT, 7L, 999_999L,
            new NailFulfillmentSlaService.Command(7, null, null, null))));
        assertEquals("NAIL_FULFILLMENT_SLA_NOT_FOUND", codeOf(() -> fulfillmentSlas.delete(TENANT, 999_999L)));

        fulfillmentSlas.delete(TENANT, created.getId());
        assertEquals(0, fulfillmentSlas.list(TENANT, new PageQuery(50, 1)).getRows().size());
    }

    private String codeOf(Runnable action) {
        return assertThrows(NailBusinessException.class, action::run).getErrorCode().getCode();
    }

    private int countWhere(String table, String where, Object... args) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE " + where, Integer.class, args);
    }
}