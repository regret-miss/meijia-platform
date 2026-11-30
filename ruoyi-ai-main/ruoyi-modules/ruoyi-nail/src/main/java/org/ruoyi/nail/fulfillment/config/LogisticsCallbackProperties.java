package org.ruoyi.nail.fulfillment.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Logistics provider callback routes ({@code /nail/logistics/{routeKey}/callback}). The route key
 * resolves tenant and carrier server-side — the callback body never names a tenant. The carrier
 * code must match the value recorded at shipment dispatch verbatim, because events attach to
 * shipments by exact (tenant, carrier, tracking) match. The concrete provider (G0-06) is not
 * selected yet; the HMAC verifier defines the reference contract for whichever vendor follows.
 */
@Data
@ConfigurationProperties(prefix = "nail.logistics.callback")
public class LogisticsCallbackProperties {

    private Map<String, Route> routes = new LinkedHashMap<>();

    @Data
    public static class Route {
        private String tenantId;
        private String carrierCode;
        private String secret;
        /** Rejects callbacks older than this window to bound the replay surface. */
        private Duration timestampTolerance = Duration.ofMinutes(10);
        private boolean enabled = true;
    }
}
