package org.ruoyi.nail.fulfillment.service;

import org.ruoyi.nail.fulfillment.config.LogisticsCallbackProperties;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;

/**
 * Reference callback verifier: HMAC-SHA256 over the exact request bytes with the route's shared
 * secret, presented as {@code x-signature: sha256=<hex>} plus {@code x-timestamp} (epoch seconds,
 * bounded by the route's replay window). The signature covers only the raw body via
 * {@link #signedPayload}; a specific logistics vendor (G0-06) overrides that single method when
 * its canonical string mixes form fields or query parameters instead.
 */
@Component
public class HmacLogisticsCallbackVerifier implements LogisticsCallbackVerifier {

    private static final String SIGNATURE_HEADER = "x-signature";
    private static final String TIMESTAMP_HEADER = "x-timestamp";
    private static final String SIGNATURE_PREFIX = "sha256=";

    @Override
    public void verify(LogisticsCallbackProperties.Route route, String rawBody, Map<String, String> headers) {
        if (route == null || !route.isEnabled() || route.getSecret() == null || route.getSecret().isBlank()) {
            throw new NailBusinessException(NailErrorCode.LOGISTICS_CALLBACK_INVALID);
        }
        String signature = header(headers, SIGNATURE_HEADER);
        String timestamp = header(headers, TIMESTAMP_HEADER);
        if (signature == null || !signature.startsWith(SIGNATURE_PREFIX)) {
            throw new NailBusinessException(NailErrorCode.LOGISTICS_CALLBACK_INVALID);
        }
        if (!withinTolerance(route, timestamp)) {
            throw new NailBusinessException(NailErrorCode.LOGISTICS_CALLBACK_INVALID);
        }
        String expected = hmacSha256(route.getSecret(), signedPayload(rawBody));
        String presented = signature.substring(SIGNATURE_PREFIX.length()).trim();
        if (!MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), presented.getBytes(StandardCharsets.UTF_8))) {
            throw new NailBusinessException(NailErrorCode.LOGISTICS_CALLBACK_INVALID);
        }
    }

    /** The exact bytes covered by the HMAC; vendors with a different canonical string override this. */
    protected byte[] signedPayload(String rawBody) {
        return (rawBody == null ? "" : rawBody).getBytes(StandardCharsets.UTF_8);
    }

    private boolean withinTolerance(LogisticsCallbackProperties.Route route, String timestamp) {
        Duration tolerance = route.getTimestampTolerance() == null ? Duration.ofMinutes(10) : route.getTimestampTolerance();
        try {
            Instant sentAt = Instant.ofEpochSecond(Long.parseLong(timestamp == null ? "" : timestamp.trim()));
            Instant now = Instant.now();
            return !sentAt.isBefore(now.minus(tolerance)) && !sentAt.isAfter(now.plus(tolerance));
        } catch (NumberFormatException malformed) {
            return false;
        }
    }

    private static String header(Map<String, String> headers, String name) {
        String value = headers == null ? null : headers.get(name);
        return value == null || value.isBlank() ? null : value;
    }

    private static String hmacSha256(String secret, byte[] payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(payload));
        } catch (Exception impossible) {
            throw new IllegalStateException("HmacSHA256 is not available", impossible);
        }
    }
}
