package org.ruoyi.nail.fulfillment.service;

import org.ruoyi.nail.fulfillment.config.LogisticsCallbackProperties;

import java.util.Map;

/**
 * Verifies one logistics provider callback before any state is touched. Implementations must
 * derive their trust from server-side route configuration only and throw
 * {@link org.ruoyi.nail.shared.exception.NailBusinessException} with a callback error on any
 * mismatch (signature, timestamp freshness, payload shape).
 */
public interface LogisticsCallbackVerifier {

    void verify(LogisticsCallbackProperties.Route route, String rawBody, Map<String, String> headers);
}
