package org.ruoyi.nail.fulfillment.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.nail.fulfillment.config.LogisticsCallbackProperties;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The HMAC verifier is the only gate between providers and shipment state; it must be airtight. */
@Tag("dev")
class HmacLogisticsCallbackVerifierTest {

    private static final String SECRET = "callback-secret-2026";
    private static final String BODY = "{\"trackingNo\":\"SF123\",\"status\":\"IN_TRANSIT\"}";

    private LogisticsCallbackProperties.Route route;
    private HmacLogisticsCallbackVerifier verifier;

    @BeforeEach
    void setUp() {
        route = new LogisticsCallbackProperties.Route();
        route.setTenantId("tenant-a");
        route.setCarrierCode("SF");
        route.setSecret(SECRET);
        route.setTimestampTolerance(Duration.ofMinutes(10));
        verifier = new HmacLogisticsCallbackVerifier();
    }

    @Test
    void validSignatureWithinWindowPasses() {
        long now = Instant.now().getEpochSecond();
        assertDoesNotThrow(() -> verifier.verify(route, BODY,
            Map.of("x-signature", "sha256=" + hmac(SECRET, BODY), "x-timestamp", String.valueOf(now))));
    }

    @Test
    void tamperedBodyOrWrongSecretIsRejected() {
        long now = Instant.now().getEpochSecond();
        assertThrows(NailBusinessException.class, () -> verifier.verify(route, BODY + " tampered",
            Map.of("x-signature", "sha256=" + hmac(SECRET, BODY), "x-timestamp", String.valueOf(now))));
        assertThrows(NailBusinessException.class, () -> verifier.verify(route, BODY,
            Map.of("x-signature", "sha256=" + hmac("other-secret", BODY), "x-timestamp", String.valueOf(now))));
    }

    @Test
    void staleOrMissingTimestampIsRejected() {
        long stale = Instant.now().minus(Duration.ofMinutes(11)).getEpochSecond();
        NailBusinessException rejected = assertThrows(NailBusinessException.class, () -> verifier.verify(route, BODY,
            Map.of("x-signature", "sha256=" + hmac(SECRET, BODY), "x-timestamp", String.valueOf(stale))));
        assertEquals(NailErrorCode.LOGISTICS_CALLBACK_INVALID, rejected.getErrorCode());
        assertThrows(NailBusinessException.class, () -> verifier.verify(route, BODY,
            Map.of("x-signature", "sha256=" + hmac(SECRET, BODY))));
        assertThrows(NailBusinessException.class, () -> verifier.verify(route, BODY,
            Map.of("x-signature", "sha256=" + hmac(SECRET, BODY), "x-timestamp", "not-a-number")));
    }

    @Test
    void malformedSignaturePrefixOrDisabledRouteIsRejected() {
        long now = Instant.now().getEpochSecond();
        assertThrows(NailBusinessException.class, () -> verifier.verify(route, BODY,
            Map.of("x-signature", "md5=" + hmac(SECRET, BODY), "x-timestamp", String.valueOf(now))));
        route.setEnabled(false);
        assertThrows(NailBusinessException.class, () -> verifier.verify(route, BODY,
            Map.of("x-signature", "sha256=" + hmac(SECRET, BODY), "x-timestamp", String.valueOf(now))));
    }

    @Test
    void futureTimestampWithinTolerancePassesForClockSkew() {
        long skewed = Instant.now().plus(Duration.ofMinutes(5)).getEpochSecond();
        assertDoesNotThrow(() -> verifier.verify(route, BODY,
            Map.of("x-signature", "sha256=" + hmac(SECRET, BODY), "x-timestamp", String.valueOf(skewed))));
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
