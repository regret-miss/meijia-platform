package org.ruoyi.nail.notification.gateway;

import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Resolves the gateway for a channel by {@link NotificationChannelGateway#supports}. Unlike the
 * touch-domain router, a missing channel is a normal degraded state (SKIPPED delivery), so
 * {@link #find} returns null instead of throwing.
 */
@Component
public class NotificationChannelGatewayRouter {

    private final List<NotificationChannelGateway> gateways;

    public NotificationChannelGatewayRouter(List<NotificationChannelGateway> gateways) {
        this.gateways = gateways;
    }

    /** Returns null when the channel is not wired; the dispatcher then marks the delivery SKIPPED. */
    public NotificationChannelGateway find(String channel) {
        for (NotificationChannelGateway gateway : gateways) {
            if (gateway.supports(channel)) {
                return gateway;
            }
        }
        return null;
    }
}
