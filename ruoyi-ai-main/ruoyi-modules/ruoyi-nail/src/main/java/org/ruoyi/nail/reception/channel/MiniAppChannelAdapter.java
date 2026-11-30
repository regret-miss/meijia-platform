package org.ruoyi.nail.reception.channel;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * UniApp（小程序 / H5）内嵌原生客服渠道适配器。
 *
 * <p>内嵌渠道由消费者通过 {@code /open/nail/support/**} 携带 {@code X-Nail-Token} 直接发起，
 * 消息落库于 {@code nail_channel_message}，前端通过轮询或同步响应直接读取，
 * 因此 {@link #send(ChannelOutboundMessage)} 直接确认落库送达，无需向外部第三方网关发起 HTTP 回调。</p>
 */
@Component
public class MiniAppChannelAdapter implements ChannelAdapter {

    public static final String CHANNEL_CODE = "MINI_APP";

    @Override
    public String channelCode() {
        return CHANNEL_CODE;
    }

    @Override
    public CallbackVerification verifyCallback(ChannelCallbackRequest request) {
        return CallbackVerification.rejected("MINI_APP uses authenticated REST endpoints instead of public webhooks");
    }

    @Override
    public List<ChannelMessage> normalizeInbound(ChannelCallbackRequest request) {
        return List.of();
    }

    @Override
    public SendResult send(ChannelOutboundMessage message) {
        return SendResult.sent("miniapp-out-" + message.messageId());
    }

    @Override
    public Optional<ChannelContact> fetchContact(String externalUserId) {
        return Optional.empty();
    }

    @Override
    public ChannelCapabilities capabilities() {
        return new ChannelCapabilities(true, false, false);
    }
}
