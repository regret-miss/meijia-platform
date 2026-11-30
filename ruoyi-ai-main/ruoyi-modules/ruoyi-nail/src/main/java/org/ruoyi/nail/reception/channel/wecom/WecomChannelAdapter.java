package org.ruoyi.nail.reception.channel.wecom;

import org.ruoyi.nail.reception.channel.CallbackVerification;
import org.ruoyi.nail.reception.channel.ChannelAdapter;
import org.ruoyi.nail.reception.channel.ChannelCallbackRequest;
import org.ruoyi.nail.reception.channel.ChannelCapabilities;
import org.ruoyi.nail.reception.channel.ChannelContact;
import org.ruoyi.nail.reception.channel.ChannelMessage;
import org.ruoyi.nail.reception.channel.ChannelOutboundMessage;
import org.ruoyi.nail.reception.channel.SendResult;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 企业微信渠道适配器（微信客服 kf 模式）。
 * 回调只携带事件通知：本适配器负责验签、解密、识别"拉取事件"；
 * 真正的消息拉取与游标推进在 {@link WecomPullService} 异步完成——
 * 回调线程不做任何外呼，保证企微 5 秒内收到 success。
 */
@Component
public class WecomChannelAdapter implements ChannelAdapter {

    public static final String CHANNEL_CODE = "WECOM";
    /** 与 MockChannelAdapter 一致的报文上限：@SaIgnore 端点在验签前必须先限长，防 DoS。 */
    static final int MAX_PAYLOAD_LENGTH = 65535;

    private final ReceptionProperties properties;
    private final WecomCustomerServiceClient client;

    public WecomChannelAdapter(ReceptionProperties properties, WecomCustomerServiceClient client) {
        this.properties = properties;
        this.client = client;
    }

    @Override
    public String channelCode() {
        return CHANNEL_CODE;
    }

    @Override
    public CallbackVerification verifyCallback(ChannelCallbackRequest request) {
        if (!properties.isWecomEnabled()) {
            return CallbackVerification.rejected("wecom channel is disabled");
        }
        if (request.rawPayload() == null || request.rawPayload().length() > MAX_PAYLOAD_LENGTH) {
            return CallbackVerification.rejected("wecom callback payload is empty or oversized");
        }
        ReceptionProperties.WecomRoute route = properties.getWecomRoutes().get(request.routeKey());
        if (route == null || blank(route.getTenantId()) || blank(route.getCorpId())
            || blank(route.getToken()) || blank(route.getEncodingAesKey())) {
            return CallbackVerification.rejected("unknown wecom callback route");
        }
        Map<String, String> headers = request.headers();
        String encrypt = WecomXml.parse(request.rawPayload()).getOrDefault("Encrypt", "");
        if (blank(encrypt)) {
            return CallbackVerification.rejected("wecom callback carries no encrypted payload");
        }
        boolean signatureValid = WecomCrypto.verifySignature(route.getToken(),
            headers.getOrDefault("timestamp", ""), headers.getOrDefault("nonce", ""), encrypt,
            headers.getOrDefault("msg_signature", ""));
        if (!signatureValid) {
            return CallbackVerification.rejected("wecom signature mismatch");
        }
        try {
            WecomCrypto.decrypt(encrypt, route.getEncodingAesKey(), route.getCorpId());
        } catch (IllegalArgumentException corruptPayload) {
            return CallbackVerification.rejected("wecom callback payload rejected: " + corruptPayload.getMessage());
        }
        return CallbackVerification.accepted(route.getTenantId().trim());
    }

    /**
     * 识别是否为 kf 消息事件（需要异步拉取）。仅在 verifyCallback 通过后调用。
     * 返回 Optional.empty() 表示不是拉取事件（如直推文本或无关事件）。
     */
    public Optional<String> inspectPullEvent(ChannelCallbackRequest request) {
        ReceptionProperties.WecomRoute route = requireRoute(request.routeKey());
        if (request.rawPayload() == null || request.rawPayload().length() > MAX_PAYLOAD_LENGTH) {
            return Optional.empty();
        }
        Map<String, String> outer = WecomXml.parse(request.rawPayload());
        String plainXml = WecomCrypto.decrypt(outer.getOrDefault("Encrypt", ""), route.getEncodingAesKey(),
            route.getCorpId());
        Map<String, String> fields = WecomXml.parse(plainXml);
        if ("kf_msg_or_event".equals(fields.get("Event"))) {
            return Optional.ofNullable(fields.get("Token"));
        }
        return Optional.empty();
    }

    /**
     * 直推文本兜底路径（kf 模式下通常不可达，保留以兼容代理代发等形态）。
     * kf 事件不走此方法——消息拉取由 {@link WecomPullService} 完成。
     */
    @Override
    public List<ChannelMessage> normalizeInbound(ChannelCallbackRequest request) {
        ReceptionProperties.WecomRoute route = requireRoute(request.routeKey());
        if (request.rawPayload() == null || request.rawPayload().length() > MAX_PAYLOAD_LENGTH) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_INPUT_INVALID, "企微回调报文为空或过大");
        }
        Map<String, String> outer = WecomXml.parse(request.rawPayload());
        String plainXml = WecomCrypto.decrypt(outer.getOrDefault("Encrypt", ""), route.getEncodingAesKey(),
            route.getCorpId());
        Map<String, String> fields = WecomXml.parse(plainXml);
        if ("text".equals(fields.get("MsgType"))) {
            return List.of(textMessage(fields.getOrDefault("MsgId", ""),
                fields.getOrDefault("FromUserName", ""), fields.getOrDefault("Content", ""),
                parseEpochSeconds(fields.get("CreateTime"))));
        }
        return List.of();
    }

    private ChannelMessage textMessage(String msgId, String externalUserId, String content, long epochSeconds) {
        if (blank(msgId) || blank(externalUserId) || blank(content)) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_INPUT_INVALID, "企微消息缺少必要字段");
        }
        if (msgId.length() > 128 || externalUserId.length() > 128 || content.length() > 4000) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_INPUT_INVALID, "企微消息字段超长");
        }
        long timestamp = epochSeconds > 0 ? epochSeconds * 1000L : System.currentTimeMillis();
        String rawPayload = "{\"channel\":\"WECOM\",\"msgId\":\"" + escape(msgId) + "\"}";
        return new ChannelMessage(msgId, externalUserId, "", "TEXT", content.trim(), rawPayload,
            new Date(timestamp));
    }

    @Override
    public SendResult send(ChannelOutboundMessage message) {
        if (!properties.isWecomEnabled()) {
            return SendResult.failed("wecom channel is disabled");
        }
        ReceptionProperties.WecomRoute route = routeForTenant(message.tenantId());
        if (route == null) {
            return SendResult.failed("wecom route is not configured for tenant");
        }
        try {
            String msgId = client.sendText(route, message.externalUserId(), message.content(),
                message.idempotencyKey());
            return SendResult.sent(msgId == null || msgId.isBlank() ? "wecom-" + message.messageId() : msgId);
        } catch (RuntimeException failure) {
            return SendResult.failed(sanitize(failure.getMessage()));
        }
    }

    @Override
    public Optional<ChannelContact> fetchContact(String externalUserId) {
        // P0 未实现外部联系人资料拉取；capabilities 中 contactLookup=false 与此保持一致。
        return Optional.empty();
    }

    @Override
    public ChannelCapabilities capabilities() {
        return new ChannelCapabilities(true, false, false);
    }

    /** GET 验证 URL：解密 echostr 原样返回；验签失败抛出业务异常。 */
    public String verifyEcho(String routeKey, String msgSignature, String timestamp, String nonce,
                             String echostr) {
        ReceptionProperties.WecomRoute route = requireRoute(routeKey);
        if (echostr == null || echostr.isBlank() || echostr.length() > MAX_PAYLOAD_LENGTH) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_CALLBACK_INVALID, "企微 URL 验证回包缺失或过大");
        }
        if (!WecomCrypto.verifySignature(route.getToken(), timestamp, nonce, echostr, msgSignature)) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_CALLBACK_INVALID, "企微 URL 验证签名不通过");
        }
        try {
            return WecomCrypto.decrypt(echostr, route.getEncodingAesKey(), route.getCorpId());
        } catch (IllegalArgumentException corruptEcho) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_CALLBACK_INVALID, "企微 URL 验证回包不合法");
        }
    }

    private ReceptionProperties.WecomRoute requireRoute(String routeKey) {
        if (!properties.isWecomEnabled()) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_CALLBACK_INVALID, "企微渠道未启用");
        }
        ReceptionProperties.WecomRoute route = properties.getWecomRoutes().get(routeKey);
        if (route == null || blank(route.getTenantId()) || blank(route.getCorpId())
            || blank(route.getEncodingAesKey())) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_CALLBACK_INVALID, "未知企微回调路由");
        }
        return route;
    }

    private ReceptionProperties.WecomRoute routeForTenant(String tenantId) {
        return properties.getWecomRoutes().values().stream()
            .filter(candidate -> tenantId != null && tenantId.equals(candidate.getTenantId()))
            .findFirst().orElse(null);
    }

    private static long parseEpochSeconds(String value) {
        try {
            return value == null ? 0L : Long.parseLong(value.trim());
        } catch (NumberFormatException invalid) {
            return 0L;
        }
    }

    private static String sanitize(String raw) {
        String safe = raw == null || raw.isBlank() ? "wecom send failed" : raw.replaceAll("\\s+", " ").trim();
        safe = safe
            .replaceAll("(?i)(access_token|secret|api[-_ ]?key|authorization)\\s*[=:]\\s*\\S+", "$1=[REDACTED]")
            .replaceAll("https?://\\S+", "[URL_REDACTED]");
        return safe.length() <= 300 ? safe : safe.substring(0, 300);
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
