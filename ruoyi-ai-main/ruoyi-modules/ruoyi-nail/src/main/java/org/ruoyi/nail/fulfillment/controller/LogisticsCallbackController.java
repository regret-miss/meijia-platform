package org.ruoyi.nail.fulfillment.controller;

import cn.dev33.satoken.annotation.SaIgnore;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.nail.fulfillment.config.LogisticsCallbackProperties;
import org.ruoyi.nail.fulfillment.service.FulfillmentService;
import org.ruoyi.nail.fulfillment.service.LogisticsCallbackVerifier;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Collections;
import java.util.Date;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * External logistics provider callback intake ({@code /nail/logistics/{routeKey}/callback}). The
 * route resolves tenant and carrier server-side; verification runs before anything is parsed
 * further, and ingestion reuses {@link FulfillmentService#recordLogisticsEvent} unchanged (its
 * event_hash unique key already dedupes replays, and a DELIVERED event advances the order through
 * the state service). Responses are plain JSON acks — the platform R envelope must never leak to
 * the provider, so exceptions are caught here.
 */
@Slf4j
@SaIgnore
@RestController
@RequestMapping("/nail/logistics")
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "nail.logistics.callback", name = "enabled", havingValue = "true",
    matchIfMissing = true)
public class LogisticsCallbackController {

    private final FulfillmentService fulfillment;
    private final LogisticsCallbackVerifier verifier;
    private final LogisticsCallbackProperties properties;
    private final ObjectMapper json;

    @PostMapping(value = "/{routeKey}/callback", consumes = MediaType.APPLICATION_JSON_VALUE,
        produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<String> callback(@PathVariable String routeKey, @RequestBody String payload,
        HttpServletRequest request) {
        LogisticsCallbackProperties.Route route = properties.getRoutes().get(routeKey);
        if (route == null) {
            return ack(HttpStatus.NOT_FOUND, false, "UNKNOWN_ROUTE");
        }
        Map<String, String> headers = new LinkedHashMap<>();
        Collections.list(request.getHeaderNames()).forEach(name ->
            headers.put(name.toLowerCase(Locale.ROOT), request.getHeader(name)));
        try {
            verifier.verify(route, payload, headers);
        } catch (NailBusinessException rejected) {
            log.warn("Logistics callback rejected, routeKey={}", routeKey);
            return ack(HttpStatus.UNAUTHORIZED, false, "INVALID_SIGNATURE");
        }
        try {
            JsonNode body = json.readTree(payload);
            String trackingNo = body.path("trackingNo").asText("");
            String status = body.path("status").asText("");
            String description = body.path("description").asText(null);
            String eventId = body.path("eventId").asText("");
            Date eventTime = Date.from(Instant.parse(body.path("eventTime").asText()));
            if (trackingNo.isBlank() || status.isBlank()) {
                return ack(HttpStatus.BAD_REQUEST, false, "INVALID_PAYLOAD");
            }
            String eventHash = sha256("logistics|" + route.getCarrierCode() + "|" + trackingNo + "|"
                + eventId + "|" + body.path("eventTime").asText() + "|" + status);
            // The hash doubles as the deterministic transition request id — exactly 64 ascii chars,
            // fitting nail_order_transition.request_id without truncation.
            fulfillment.recordLogisticsEvent(route.getTenantId(), route.getCarrierCode(), trackingNo, eventTime,
                status, description, eventHash, eventHash);
            return ack(HttpStatus.OK, true, "ACCEPTED");
        } catch (NailBusinessException unknownTracking) {
            if (NailErrorCode.FULFILLMENT_LOGISTICS_INVALID.equals(unknownTracking.getErrorCode())) {
                // Acknowledge so the provider stops retrying a tracking number we never shipped.
                log.warn("Logistics callback for unknown shipment, routeKey={}", routeKey);
                return ack(HttpStatus.OK, false, "UNKNOWN_TRACKING");
            }
            throw unknownTracking;
        } catch (Exception malformed) {
            log.warn("Logistics callback payload malformed, routeKey={}", routeKey);
            return ack(HttpStatus.BAD_REQUEST, false, "INVALID_PAYLOAD");
        }
    }

    private static ResponseEntity<String> ack(HttpStatus status, boolean accepted, String reason) {
        String body = "{\"accepted\":" + accepted + ",\"reason\":\"" + reason + "\"}";
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON).body(body);
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception impossible) {
            throw new IllegalStateException("SHA-256 is not available", impossible);
        }
    }
}
