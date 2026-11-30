package org.ruoyi.nail.artisan;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.ruoyi.nail.artisan.service.ArtisanService;
import org.ruoyi.nail.fulfillment.FulfillmentMySqlTestSupport;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;

import java.time.LocalDate;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.*;

/** F08 dispatch path: idempotent dispatch, capacity consumption on accept, reject/expire rollbacks. */
@Tag("dev")
@EnabledIfSystemProperty(named = "nail.test.mysql", matches = "true")
class ArtisanMySqlTest extends FulfillmentMySqlTestSupport {

    @BeforeEach
    void seed() {
        seedBase();
    }

    @Test
    void artisanLifecycleRegistersActivatesSuspendsAndManagesCapacity() {
        var registered = artisanService().register(TENANT, ARTISAN_USER, "美甲师A", null, "reg-0001");
        assertEquals("PENDING", registered.getStatus());
        assertEquals(1, count("nail_artisan"));
        // Replays: same create key or same admin user both return the existing row.
        assertEquals(registered.getId(), artisanService().register(TENANT, ARTISAN_USER, "美甲师A", null, "reg-0001").getId());
        assertEquals(registered.getId(), artisanService().register(TENANT, ARTISAN_USER, "美甲师A", null, "reg-0002").getId());
        assertEquals(1, count("nail_artisan"));

        var activated = artisanService().activate(TENANT, registered.getId(), "act-0001", 1L);
        assertEquals("ACTIVE", activated.getStatus());
        var suspended = artisanService().suspend(TENANT, registered.getId(), "sus-0001", 1L);
        assertEquals("SUSPENDED", suspended.getStatus());
        // CAS: activate only applies to PENDING rows.
        var failure = assertThrows(NailBusinessException.class,
            () -> artisanService().activate(TENANT, registered.getId(), "act-0002", 1L));
        assertEquals(NailErrorCode.ARTISAN_STATE_INVALID, failure.getErrorCode());
        assertEquals(2, count("nail_assignment_event")); // ACTIVATE/SUSPEND audits (assignment_id = artisan id)

        var capacity = artisanService().upsertCapacity(TENANT, registered.getId(),
            LocalDate.now(ZoneOffset.UTC), 3, "cap-0001", 1L);
        assertEquals(3, capacity.getCapacity());
        assertEquals(0, capacity.getUsed());
        var updated = artisanService().upsertCapacity(TENANT, registered.getId(),
            LocalDate.now(ZoneOffset.UTC), 5, "cap-0002", 1L);
        assertEquals(5, updated.getCapacity());
        assertEquals(1, count("nail_artisan_capacity"));

        var skill = artisanService().addSkill(TENANT, registered.getId(), "CAT", "SENIOR", "skill-0001", 1L);
        assertEquals("CAT", skill.getCraftCode());
        assertEquals(skill.getId(), artisanService().addSkill(TENANT, registered.getId(), "CAT", "STANDARD", "skill-0002", 1L).getId());
        assertEquals(1, count("nail_artisan_skill"));
        assertThrows(NailBusinessException.class,
            () -> artisanService().addSkill(TENANT, registered.getId(), "GEL", "MASTER", "skill-0003", 1L));
    }

    @Test
    void dispatchRequiresConfirmedUnassignedOrderAndReplaysAreIdempotent() {
        seedArtisan(ARTISAN_ID, ARTISAN_USER, "ACTIVE");
        seedCapacity(ARTISAN_ID, 2, 0);
        long orderId = createPaidOrder("request-ord-0001");

        var dispatched = assignments.dispatch(TENANT, orderId, ARTISAN_ID, "dispatch-0001", 1L);
        assertEquals("OFFERED", dispatched.getStatus());
        assertEquals(1, dispatched.getAttempt());
        assertEquals("ASSIGNED", states.require(TENANT, orderId).getFulfillmentStatus());
        assertEquals(1, count("nail_order_assignment"));
        assertEquals(1, count("nail_assignment_event"));

        // Same requestId replay: no second offer row, no second order transition.
        var replayed = assignments.dispatch(TENANT, orderId, ARTISAN_ID, "dispatch-0001", 1L);
        assertEquals(dispatched.getId(), replayed.getId());
        assertEquals(1, count("nail_order_assignment"));
        assertEquals("ASSIGNED", states.require(TENANT, orderId).getFulfillmentStatus());

        // A genuinely new dispatch is refused: the order is no longer CONFIRMED+UNASSIGNED.
        var failure = assertThrows(NailBusinessException.class,
            () -> assignments.dispatch(TENANT, orderId, ARTISAN_ID, "dispatch-0002", 1L));
        assertEquals(NailErrorCode.TRADE_STATE_INVALID, failure.getErrorCode());
    }

    @Test
    void acceptConsumesCapacityAndAdvancesOrder() {
        seedArtisan(ARTISAN_ID, ARTISAN_USER, "ACTIVE");
        seedCapacity(ARTISAN_ID, 2, 0);
        long orderId = createPaidOrder("request-ord-0001");
        long assignmentId = assignments.dispatch(TENANT, orderId, ARTISAN_ID, "dispatch-0001", 1L).getId();

        // A different admin account may not answer someone else's offer.
        var forbidden = assertThrows(NailBusinessException.class,
            () -> assignments.accept(TENANT, assignmentId, "accept-foreign-0001", 9999L));
        assertEquals(NailErrorCode.ARTISAN_FORBIDDEN, forbidden.getErrorCode());

        var accepted = assignments.accept(TENANT, assignmentId, "accept-0001", ARTISAN_USER);
        assertEquals("ACCEPTED", accepted.getStatus());
        assertEquals("ACCEPTED", states.require(TENANT, orderId).getFulfillmentStatus());
        assertEquals(1, jdbc.queryForObject(
            "SELECT used FROM nail_artisan_capacity WHERE artisan_id = ?", Integer.class, ARTISAN_ID));

        // Second accept (new requestId) is a state error; capacity was consumed exactly once.
        var twice = assertThrows(NailBusinessException.class,
            () -> assignments.accept(TENANT, assignmentId, "accept-0002", ARTISAN_USER));
        assertEquals(NailErrorCode.ARTISAN_ASSIGNMENT_STATE_INVALID, twice.getErrorCode());
        assertEquals(1, jdbc.queryForObject(
            "SELECT used FROM nail_artisan_capacity WHERE artisan_id = ?", Integer.class, ARTISAN_ID));

        // Deadline enforcement: an overdue offer can no longer be accepted.
        long overdueOrder = createPaidOrder("request-ord-0002");
        long overdueAssignment = assignments.dispatch(TENANT, overdueOrder, ARTISAN_ID, "dispatch-0003", 1L).getId();
        jdbc.update("UPDATE nail_order_assignment SET deadline_time = DATE_SUB(NOW(3), INTERVAL 1 MINUTE) WHERE id = ?",
            overdueAssignment);
        var late = assertThrows(NailBusinessException.class,
            () -> assignments.accept(TENANT, overdueAssignment, "accept-0003", ARTISAN_USER));
        assertEquals(NailErrorCode.ARTISAN_ASSIGNMENT_STATE_INVALID, late.getErrorCode());
    }

    @Test
    void rejectReturnsOrderToUnassignedPool() {
        seedArtisan(ARTISAN_ID, ARTISAN_USER, "ACTIVE");
        seedCapacity(ARTISAN_ID, 2, 0);
        long orderId = createPaidOrder("request-ord-0001");
        long assignmentId = assignments.dispatch(TENANT, orderId, ARTISAN_ID, "dispatch-0001", 1L).getId();

        var rejected = assignments.reject(TENANT, assignmentId, "reject-0001", "档期冲突", ARTISAN_USER);
        assertEquals("REJECTED", rejected.getStatus());
        assertEquals("档期冲突", rejected.getReason());
        assertEquals("UNASSIGNED", states.require(TENANT, orderId).getFulfillmentStatus());
        assertEquals(0, jdbc.queryForObject(
            "SELECT used FROM nail_artisan_capacity WHERE artisan_id = ?", Integer.class, ARTISAN_ID));

        var again = assertThrows(NailBusinessException.class,
            () -> assignments.reject(TENANT, assignmentId, "reject-0002", "again", ARTISAN_USER));
        assertEquals(NailErrorCode.ARTISAN_ASSIGNMENT_STATE_INVALID, again.getErrorCode());
    }

    @Test
    void expiryJobFlipsOverdueOffersAndReturnsOrdersToUnassigned() {
        seedArtisan(ARTISAN_ID, ARTISAN_USER, "ACTIVE");
        seedCapacity(ARTISAN_ID, 2, 0);
        long orderOne = createPaidOrder("request-ord-0001");
        long orderTwo = createPaidOrder("request-ord-0002");
        long assignmentOne = assignments.dispatch(TENANT, orderOne, ARTISAN_ID, "dispatch-0001", 1L).getId();
        long assignmentTwo = assignments.dispatch(TENANT, orderTwo, ARTISAN_ID, "dispatch-0002", 1L).getId();

        int expired = assignments.expireOverdue(); // deadlines are in the future: nothing to do
        assertEquals(0, expired);

        jdbc.update("UPDATE nail_order_assignment SET deadline_time = DATE_SUB(NOW(3), INTERVAL 1 MINUTE)");
        expired = assignments.expireOverdue();
        assertEquals(2, expired);
        assertEquals("EXPIRED", jdbc.queryForObject(
            "SELECT status FROM nail_order_assignment WHERE id = ?", String.class, assignmentOne));
        assertEquals("EXPIRED", jdbc.queryForObject(
            "SELECT status FROM nail_order_assignment WHERE id = ?", String.class, assignmentTwo));
        assertEquals("UNASSIGNED", states.require(TENANT, orderOne).getFulfillmentStatus());
        assertEquals("UNASSIGNED", states.require(TENANT, orderTwo).getFulfillmentStatus());
        assertEquals(2, jdbc.queryForObject(
            "SELECT COUNT(*) FROM nail_assignment_event WHERE operation = 'EXPIRE'", Integer.class));
        // Expired offers never consumed a slot.
        assertEquals(0, jdbc.queryForObject(
            "SELECT used FROM nail_artisan_capacity WHERE artisan_id = ?", Integer.class, ARTISAN_ID));
        // A subsequent dispatch is a new attempt on the same order.
        var redispatched = assignments.dispatch(TENANT, orderOne, ARTISAN_ID, "dispatch-0003", 1L);
        assertEquals(2, redispatched.getAttempt());
        assertEquals("ASSIGNED", states.require(TENANT, orderOne).getFulfillmentStatus());

        int outboxDispatched = jdbc.queryForObject(
            "SELECT COUNT(*) FROM nail_outbox_event WHERE event_type = 'ORDER_DISPATCHED'", Integer.class);
        assertEquals(3, outboxDispatched);
    }

    @Test
    void concurrentAcceptOfSameOfferWinsExactlyOnce() throws Exception {
        seedArtisan(ARTISAN_ID, ARTISAN_USER, "ACTIVE");
        seedCapacity(ARTISAN_ID, 2, 0);
        long orderId = createPaidOrder("request-ord-0001");
        long assignmentId = assignments.dispatch(TENANT, orderId, ARTISAN_ID, "dispatch-0001", 1L).getId();

        var executor = java.util.concurrent.Executors.newFixedThreadPool(4);
        try {
            var tasks = java.util.stream.IntStream.range(0, 8)
                .<java.util.concurrent.Callable<String>>mapToObj(i -> () -> {
                    try {
                        assignments.accept(TENANT, assignmentId, "accept-race-" + i, ARTISAN_USER);
                        return "ACCEPTED";
                    } catch (NailBusinessException conflict) {
                        return conflict.getErrorCode().getCode();
                    }
                }).toList();
            var outcomes = new java.util.HashSet<String>();
            for (var result : executor.invokeAll(tasks)) {
                outcomes.add(result.get(15, java.util.concurrent.TimeUnit.SECONDS));
            }
            // Exactly one thread completes the accept; every other thread sees a clean state error.
            assertTrue(outcomes.contains("ACCEPTED"), "并发接单必须有一个成功，实际 " + outcomes);
            assertTrue(outcomes.stream().allMatch(o -> o.equals("ACCEPTED")
                    || o.equals("NAIL_ARTISAN_ASSIGNMENT_STATE_INVALID")),
                "并发接单只允许成功或状态冲突，实际 " + outcomes);
        } finally {
            executor.shutdownNow();
        }
        assertEquals("ACCEPTED", jdbc.queryForObject(
            "SELECT status FROM nail_order_assignment WHERE id = ?", String.class, assignmentId));
        assertEquals("ACCEPTED", states.require(TENANT, orderId).getFulfillmentStatus());
        assertEquals(1, jdbc.queryForObject(
            "SELECT used FROM nail_artisan_capacity WHERE artisan_id = ?", Integer.class, ARTISAN_ID));
        assertEquals(1, jdbc.queryForObject(
            "SELECT COUNT(*) FROM nail_order_transition WHERE order_id = ? AND operation = 'ASSIGN_ACCEPT'",
            Integer.class, orderId));
    }

    private static ArtisanService artisanService() {
        return context.getBean(ArtisanService.class);
    }
}
