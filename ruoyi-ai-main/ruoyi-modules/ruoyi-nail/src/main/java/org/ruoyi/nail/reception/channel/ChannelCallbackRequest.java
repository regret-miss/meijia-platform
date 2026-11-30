package org.ruoyi.nail.reception.channel;

import java.util.Map;

public record ChannelCallbackRequest(String routeKey, Map<String, String> headers, String rawPayload) {
}

