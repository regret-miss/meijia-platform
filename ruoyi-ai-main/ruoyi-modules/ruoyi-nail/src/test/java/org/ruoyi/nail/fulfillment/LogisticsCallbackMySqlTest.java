package org.ruoyi.nail.fulfillment;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.ruoyi.nail.fulfillment.config.LogisticsCallbackProperties;
import org.ruoyi.nail.fulfillment.controller.LogisticsCallbackController;
import org.ruoyi.nail.fulfillment.service.FulfillmentService;
import org.ruoyi.nail.fulfillment.service.HmacLogisticsCallbackVerifier;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * End-to-end provider callback: HMAC gate → recordLogisticsEvent → state progression. Proves the
 * external intake converges an order to RECEIVED on a DELIVERED push and dedupes replays by hash
 * without duplicating shipment events.
 */
@Tag("dev")
@EnabledIfSystemProperty(named = "nail.test.mysql", matches = "true")
class LogisticsCallbackMySqlTest extends FulfillmentMySqlTestSupport {

    private static final String SECRET = "callback-secret-2026";

    private LogisticsCallbackController controller;

    @BeforeEach
    void seed() {
        seedBase();
        seedArtisan(ARTISAN_ID, ARTISAN_USER, "ACTIVE");
        seedCapacity(ARTISAN_ID, 5, 0);
        LogisticsCallbackProperties properties = new LogisticsCallbackProperties();
        LogisticsCallbackProperties.Route route = new LogisticsCallbackProperties.Route();
        route.setTenantId(TENANT);
        route.setCarrierCode("SF");
        route.setSecret(SECRET);
        properties.getRoutes().put("main", route);
        controller = new LogisticsCallbackController(context.getBean(FulfillmentService.class),
            new HmacLogisticsCallbackVerifier(), properties, new ObjectMapper());
    }

    @Test
    void signedCallbacksProgressTheOrderAndDedupeReplays() {
        long orderId = shippedOrder("cb-0001");
        String trackingNo = trackingNo(orderId);
        assertEquals("SHIPPED", orderFulfillmentStatus(orderId));

        ResponseEntity<String> transit = post("""
            {"trackingNo":"%s","eventTime":"2026-09-15T10:00:00Z","status":"IN_TRANSIT",
             "description":"运输中","eventId":"evt-1"}
            """.formatted(trackingNo));
        assertEquals(HttpStatus.OK, transit.getStatusCode());
        assertTrue(transit.getBody().contains("\"accepted\":true"));
        assertEquals("SHIPPED", orderFulfillmentStatus(orderId));
        assertEquals(1, count("nail_logistics_event"));

        ResponseEntity<String> delivered = post("""
            {"trackingNo":"%s","eventTime":"2026-09-15T18:30:00Z","status":"DELIVERED",
             "description":"已签收","eventId":"evt-2"}
            """.formatted(trackingNo));
        assertEquals(HttpStatus.OK, delivered.getStatusCode());
        assertEquals("RECEIVED", orderFulfillmentStatus(orderId));
        assertEquals("COMPLETED",
            jdbc.queryForObject("SELECT order_status FROM nail_order WHERE id = ?", String.class, orderId));
        assertEquals(1, jdbc.queryForObject(
            "SELECT COUNT(*) FROM nail_outbox_event WHERE event_type = 'ORDER_DELIVERED'", Integer.class));

        // Provider retry of the same event: deduped by event_hash, no second row or transition.
        ResponseEntity<String> replay = post("""
            {"trackingNo":"%s","eventTime":"2026-09-15T18:30:00Z","status":"DELIVERED",
             "description":"已签收","eventId":"evt-2"}
            """.formatted(trackingNo));
        assertEquals(HttpStatus.OK, replay.getStatusCode());
        assertTrue(replay.getBody().contains("\"accepted\":true"));
        assertEquals(2, count("nail_logistics_event"));
    }

    @Test
    void badSignatureUnknownTrackingAndUnknownRoutesAreRefusedSafely() {
        long orderId = shippedOrder("cb-0002");
        String trackingNo = trackingNo(orderId);

        // Tampered body: the signature no longer matches.
        String payload = """
            {"trackingNo":"%s","eventTime":"2026-09-15T10:00:00Z","status":"IN_TRANSIT","eventId":"evt-x"}
            """.formatted(trackingNo);
        MockHttpServletRequest tampered = new MockHttpServletRequest();
        tampered.addHeader("X-Signature", "sha256=" + hmac(SECRET, payload + "x"));
        tampered.addHeader("X-Timestamp", String.valueOf(Instant.now().getEpochSecond()));
        ResponseEntity<String> rejected = controller.callback("main", payload, tampered);
        assertEquals(HttpStatus.UNAUTHORIZED, rejected.getStatusCode());
        assertTrue(rejected.getBody().contains("INVALID_SIGNATURE"));
        assertEquals(0, count("nail_logistics_event"));

        // Valid signature but a tracking number we never shipped: acked so the provider stops.
        String unknownTracking = """
            {"trackingNo":"SF-UNKNOWN","eventTime":"2026-09-15T10:00:00Z","status":"IN_TRANSIT","eventId":"evt-y"}
            """;
        ResponseEntity<String> unknown = post(unknownTracking);
        assertEquals(HttpStatus.OK, unknown.getStatusCode());
        assertTrue(unknown.getBody().contains("UNKNOWN_TRACKING"));

        // Unknown route key never leaks configuration details.
        ResponseEntity<String> unknownRoute = controller.callback("nope", payload, signedRequest(payload));
        assertEquals(HttpStatus.NOT_FOUND, unknownRoute.getStatusCode());
        assertTrue(unknownRoute.getBody().contains("UNKNOWN_ROUTE"));
    }

    private ResponseEntity<String> post(String payload) {
        return controller.callback("main", payload, signedRequest(payload));
    }

    private MockHttpServletRequest signedRequest(String payload) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Signature", "sha256=" + hmac(SECRET, payload));
        request.addHeader("X-Timestamp", String.valueOf(Instant.now().getEpochSecond()));
        return request;
    }

    private long acceptedAndStarted(String suffix) {
        long orderId = createPaidOrder("request-" + suffix);
        long assignmentId = assignments.dispatch(TENANT, orderId, ARTISAN_ID, "dispatch-" + suffix, 1L).getId();
        assignments.accept(TENANT, assignmentId, "accept-" + suffix, ARTISAN_USER);
        fulfillment.startProduction(TENANT, assignmentId, "start-" + suffix, ARTISAN_USER);
        return orderId;
    }

    private long shippedOrder(String suffix) {
        long orderId = acceptedAndStarted(suffix);
        long taskId = fulfillment.submitForInspection(TENANT, latestTaskId(orderId), "submit-" + suffix,
            ARTISAN_USER).getId();
        fulfillment.recordInspection(TENANT, taskId,
            List.of(new FulfillmentService.InspectionItem("SIZE", "PASS", null),
                new FulfillmentService.InspectionItem("PATTERN", "PASS", null)),
            "qc-" + suffix, 1L);
        fulfillment.ship(TENANT, orderId, "SF", "SF-" + suffix, "ship-" + suffix, 1L);
        return orderId;
    }

    private long latestTaskId(long orderId) {
        return jdbc.queryForObject(
            "SELECT id FROM nail_production_task WHERE order_id = ? ORDER BY round DESC LIMIT 1", Long.class, orderId);
    }

    private String trackingNo(long orderId) {
        return jdbc.queryForObject("SELECT tracking_no FROM nail_shipment WHERE order_id = ?", String.class, orderId);
    }

    private String orderFulfillmentStatus(long orderId) {
        return jdbc.queryForObject("SELECT fulfillment_status FROM nail_order WHERE id = ?", String.class, orderId);
    }

    private static String hmac(String secret, String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
