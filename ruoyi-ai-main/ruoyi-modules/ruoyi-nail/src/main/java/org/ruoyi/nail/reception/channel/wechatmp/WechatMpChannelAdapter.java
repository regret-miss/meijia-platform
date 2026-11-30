package org.ruoyi.nail.reception.channel.wechatmp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.nail.reception.channel.CallbackVerification;
import org.ruoyi.nail.reception.channel.ChannelAdapter;
import org.ruoyi.nail.reception.channel.ChannelCallbackRequest;
import org.ruoyi.nail.reception.channel.ChannelCapabilities;
import org.ruoyi.nail.reception.channel.ChannelContact;
import org.ruoyi.nail.reception.channel.ChannelMessage;
import org.ruoyi.nail.reception.channel.ChannelOutboundMessage;
import org.ruoyi.nail.reception.channel.SendResult;
import org.ruoyi.nail.reception.channel.wecom.WecomCrypto;
import org.ruoyi.nail.reception.channel.wecom.WecomHttp;
import org.ruoyi.nail.reception.channel.wecom.WecomXml;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.stereotype.Component;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 微信公众号（服务号 / 订阅号）渠道适配器。
 *
 * <p>支持能力：</p>
 * <ul>
 *   <li>GET 服务器 URL 签名校验（{@code signature = SHA1(sort(token, timestamp, nonce))}）</li>
 *   <li>POST 接收粉丝文本消息与菜单点击事件（同时兼容明文模式与 aes 加密安全模式）</li>
 *   <li>调用公众号客服消息接口（{@code cgi-bin/message/custom/send}）异步下发 AI 自动回复或后台店员人工回复</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WechatMpChannelAdapter implements ChannelAdapter {

    public static final String CHANNEL_CODE = "WECHAT_MP";
    private static final int MAX_PAYLOAD_LENGTH = 65535;
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final ReceptionProperties properties;
    private final WecomHttp http;
    private final ConcurrentHashMap<String, CachedToken> tokens = new ConcurrentHashMap<>();

    @Override
    public String channelCode() {
        return CHANNEL_CODE;
    }

    /**
     * 公众号 GET URL 验证：校验 signature 后原样返回 echostr。
     */
    public String verifyUrl(String routeKey, String signature, String timestamp, String nonce, String echostr) {
        ReceptionProperties.WechatMpRoute route = requireRoute(routeKey);
        if (echostr == null || echostr.isBlank() || echostr.length() > 2048) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_CALLBACK_INVALID, "公众号 URL 验证 echostr 缺失");
        }
        if (!WecomCrypto.verifySignature(route.getToken(), timestamp, nonce, "", signature)) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_CALLBACK_INVALID, "公众号 URL 验证签名不匹配");
        }
        return echostr;
    }

    @Override
    public CallbackVerification verifyCallback(ChannelCallbackRequest request) {
        if (!properties.isWechatMpEnabled()) {
            return CallbackVerification.rejected("wechat mp channel is disabled");
        }
        if (request.rawPayload() == null || request.rawPayload().length() > MAX_PAYLOAD_LENGTH) {
            return CallbackVerification.rejected("wechat mp callback payload is empty or oversized");
        }
        ReceptionProperties.WechatMpRoute route = properties.getWechatMpRoutes().get(request.routeKey());
        if (route == null || blank(route.getTenantId()) || blank(route.getToken())) {
            return CallbackVerification.rejected("unknown wechat mp callback route");
        }
        Map<String, String> headers = request.headers();
        String timestamp = headers.getOrDefault("timestamp", "");
        String nonce = headers.getOrDefault("nonce", "");
        String encryptType = headers.getOrDefault("encrypt_type", "");
        if ("aes".equalsIgnoreCase(encryptType)) {
            if (blank(route.getEncodingAesKey()) || blank(route.getAppId())) {
                return CallbackVerification.rejected("wechat mp aes mode requires encodingAesKey and appId");
            }
            String encrypt = WecomXml.parse(request.rawPayload()).getOrDefault("Encrypt", "");
            String msgSig = headers.getOrDefault("msg_signature", "");
            if (blank(encrypt) || !WecomCrypto.verifySignature(route.getToken(), timestamp, nonce, encrypt, msgSig)) {
                return CallbackVerification.rejected("wechat mp msg_signature mismatch");
            }
            try {
                WecomCrypto.decrypt(encrypt, route.getEncodingAesKey(), route.getAppId());
            } catch (IllegalArgumentException invalid) {
                return CallbackVerification.rejected("wechat mp payload decrypt failed");
            }
        } else {
            String signature = headers.getOrDefault("signature", "");
            if (!WecomCrypto.verifySignature(route.getToken(), timestamp, nonce, "", signature)) {
                return CallbackVerification.rejected("wechat mp signature mismatch");
            }
        }
        return CallbackVerification.accepted(route.getTenantId().trim());
    }

    @Override
    public List<ChannelMessage> normalizeInbound(ChannelCallbackRequest request) {
        ReceptionProperties.WechatMpRoute route = requireRoute(request.routeKey());
        if (request.rawPayload() == null || request.rawPayload().length() > MAX_PAYLOAD_LENGTH) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_INPUT_INVALID, "公众号回调报文为空或过大");
        }
        Map<String, String> fields = WecomXml.parse(request.rawPayload());
        if ("aes".equalsIgnoreCase(request.headers().getOrDefault("encrypt_type", ""))
            && fields.containsKey("Encrypt")) {
            String decryptedXml = WecomCrypto.decrypt(fields.get("Encrypt"),
                route.getEncodingAesKey(), route.getAppId());
            fields = WecomXml.parse(decryptedXml);
        }
        String msgType = fields.getOrDefault("MsgType", "");
        String fromUser = fields.getOrDefault("FromUserName", "");
        long createTimeSec = parseEpochSeconds(fields.get("CreateTime"));
        long timestamp = createTimeSec > 0 ? createTimeSec * 1000L : System.currentTimeMillis();

        if ("text".equalsIgnoreCase(msgType)) {
            String msgId = fields.getOrDefault("MsgId", "");
            String content = fields.getOrDefault("Content", "");
            if (blank(msgId) || blank(fromUser) || blank(content)) {
                return List.of();
            }
            String rawPayload = "{\"channel\":\"WECHAT_MP\",\"msgId\":\"" + escape(msgId) + "\"}";
            return List.of(new ChannelMessage(msgId, fromUser, "", "TEXT", content.trim(),
                rawPayload, new Date(timestamp)));
        }
        if ("event".equalsIgnoreCase(msgType)) {
            String event = fields.getOrDefault("Event", "");
            String eventKey = fields.getOrDefault("EventKey", "");
            // 粉丝点击自定义菜单中的「AI客服」或关注事件时，转换为一条问候消息进入接待会话
            if ("CLICK".equalsIgnoreCase(event) && !blank(eventKey)) {
                String syntheticId = "mp-click-" + fromUser + "-" + timestamp;
                String rawPayload = "{\"channel\":\"WECHAT_MP\",\"event\":\"CLICK\",\"key\":\"" + escape(eventKey) + "\"}";
                return List.of(new ChannelMessage(syntheticId, fromUser, "", "TEXT", eventKey.trim(),
                    rawPayload, new Date(timestamp)));
            }
        }
        return List.of();
    }

    @Override
    public SendResult send(ChannelOutboundMessage message) {
        if (!properties.isWechatMpEnabled()) {
            return SendResult.failed("wechat mp channel is disabled");
        }
        ReceptionProperties.WechatMpRoute route = routeForTenant(message.tenantId());
        if (route == null) {
            return SendResult.failed("wechat mp route is not configured for tenant");
        }
        if (blank(route.getAppId()) || blank(route.getAppSecret())) {
            log.warn("Wechat MP appId/appSecret is missing for tenant={}, cannot send outbound message {}",
                message.tenantId(), message.messageId());
            return SendResult.failed("wechat mp appId or appSecret is not configured");
        }
        try {
            String token = accessToken(route);
            ObjectNode body = MAPPER.createObjectNode();
            body.put("touser", message.externalUserId());
            body.put("msgtype", "text");
            body.putObject("text").put("content", message.content());
            String response = http.postJson(
                "https://api.weixin.qq.com/cgi-bin/message/custom/send?access_token=" + urlEncode(token),
                body.toString());
            JsonNode root = MAPPER.readTree(response == null ? "{}" : response);
            int errCode = root.path("errcode").asInt(0);
            if (errCode != 0) {
                return SendResult.failed("wechat mp send errcode=" + errCode);
            }
            return SendResult.sent("wechatmp-out-" + message.messageId());
        } catch (Exception failure) {
            log.warn("Wechat MP customer service send failed: {}", failure.getMessage());
            return SendResult.failed("wechat mp send failed: " + failure.getClass().getSimpleName());
        }
    }

    /**
     * 构造微信公众号被动回复 XML（在 5 秒窗口内同步完成 AI 决策时可直接返回给微信服务器，免调 custom/send）。
     */
    public static String buildPassiveTextXml(String toUserOpenId, String fromMpAccount, String content) {
        long nowSec = System.currentTimeMillis() / 1000L;
        return "<xml>"
            + "<ToUserName><![CDATA[" + cdataSafe(toUserOpenId) + "]]></ToUserName>"
            + "<FromUserName><![CDATA[" + cdataSafe(fromMpAccount) + "]]></FromUserName>"
            + "<CreateTime>" + nowSec + "</CreateTime>"
            + "<MsgType><![CDATA[text]]></MsgType>"
            + "<Content><![CDATA[" + cdataSafe(content) + "]]></Content>"
            + "</xml>";
    }

    @Override
    public Optional<ChannelContact> fetchContact(String externalUserId) {
        return Optional.empty();
    }

    @Override
    public ChannelCapabilities capabilities() {
        return new ChannelCapabilities(true, false, false);
    }

    private String accessToken(ReceptionProperties.WechatMpRoute route) {
        String key = route.getAppId();
        CachedToken cached = tokens.get(key);
        Instant now = Instant.now();
        if (cached != null && now.isBefore(cached.expiresAt())) {
            return cached.token();
        }
        synchronized (this) {
            cached = tokens.get(key);
            if (cached != null && now.isBefore(cached.expiresAt())) {
                return cached.token();
            }
            String url = "https://api.weixin.qq.com/cgi-bin/token?grant_type=client_credential&appid="
                + urlEncode(route.getAppId()) + "&secret=" + urlEncode(route.getAppSecret());
            try {
                JsonNode root = MAPPER.readTree(http.get(url));
                String token = root.path("access_token").asText("");
                if (token.isBlank()) {
                    throw new IllegalStateException("wechat mp token empty: " + root.path("errmsg").asText(""));
                }
                long ttl = root.path("expires_in").asLong(7200);
                CachedToken fresh = new CachedToken(token, Instant.now().plusSeconds(Math.max(60, ttl - 300)));
                tokens.put(key, fresh);
                return fresh.token();
            } catch (Exception e) {
                throw new IllegalStateException("wechat mp get token failed", e);
            }
        }
    }

    private ReceptionProperties.WechatMpRoute requireRoute(String routeKey) {
        if (!properties.isWechatMpEnabled()) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_CALLBACK_INVALID, "微信公众号渠道未启用");
        }
        ReceptionProperties.WechatMpRoute route = properties.getWechatMpRoutes().get(routeKey);
        if (route == null || blank(route.getTenantId()) || blank(route.getToken())) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_CALLBACK_INVALID, "未知微信公众号回调路由");
        }
        return route;
    }

    private ReceptionProperties.WechatMpRoute routeForTenant(String tenantId) {
        return properties.getWechatMpRoutes().values().stream()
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

    private static String urlEncode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    private static String escape(String value) {
        return (value == null ? "" : value).replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static String cdataSafe(String value) {
        return (value == null ? "" : value).replace("]]>", "]] >");
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private record CachedToken(String token, Instant expiresAt) {
    }
}
