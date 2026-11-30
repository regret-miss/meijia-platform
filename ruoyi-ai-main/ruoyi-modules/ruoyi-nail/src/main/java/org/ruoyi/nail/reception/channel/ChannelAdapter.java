package org.ruoyi.nail.reception.channel;

import java.util.List;
import java.util.Optional;

public interface ChannelAdapter {
    String channelCode();
    CallbackVerification verifyCallback(ChannelCallbackRequest request);
    List<ChannelMessage> normalizeInbound(ChannelCallbackRequest request);
    SendResult send(ChannelOutboundMessage message);
    Optional<ChannelContact> fetchContact(String externalUserId);
    ChannelCapabilities capabilities();
}

