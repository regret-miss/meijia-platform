package org.ruoyi.nail.reception.channel.wecom;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/**
 * 微信客服（kf）消息 API 客户端：sync_msg 拉取 + send_msg 发送。
 * 企微不在回调里直接推送客户单聊内容（隐私限制），回调只携带
 * kf_msg_or_event 事件通知，真正的消息必须用回调里的 Token 调 sync_msg 拉取。
 * send_msg 支持可选 msgid 幂等字段（企微 5 分钟窗口内去重）；企微限制 msgid 最长
 * 32 字符，超长幂等键在此做 SHA-256 截断，保证去重键稳定且不静默丢失。
 */
@Component
public class WecomCustomerServiceClient {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int MAX_MSG_ID_LENGTH = 32;

    private final WecomHttp http;
    private final WecomTokenService tokenService;

    public WecomCustomerServiceClient(WecomHttp http, WecomTokenService tokenService) {
        this.http = http;
        this.tokenService = tokenService;
    }

    public record KfMessage(String msgId, String externalUserId, String content, String msgType, long sendTime) {
    }

    public record SyncResult(List<KfMessage> customerMessages, String nextCursor, boolean hasMore) {
    }

    public SyncResult syncMessages(ReceptionProperties.WecomRoute route, String callbackToken, String cursor) {
        ObjectNode body = MAPPER.createObjectNode();
        body.put("cursor", cursor == null ? "" : cursor);
        body.put("token", callbackToken == null ? "" : callbackToken);
        body.put("limit", 1000);
        body.put("voice_format", 0);
        if (StringUtils.hasText(route.getOpenKfId())) {
            body.put("open_kfid", route.getOpenKfId());
        }
        String response = http.postJson(
            "https://qyapi.weixin.qq.com/cgi-bin/kf/sync_msg?access_token=" + tokenService.token(route),
            body.toString());
        JsonNode root = parse(response);
        requireOk(root, "sync_msg");
        List<KfMessage> messages = new ArrayList<>();
        JsonNode msgList = root.path("msg_list");
        if (msgList.isArray()) {
            for (JsonNode node : msgList) {
                KfMessage message = toMessage(node);
                if (message != null) {
                    messages.add(message);
                }
            }
        }
        return new SyncResult(messages, root.path("next_cursor").asText(cursor == null ? "" : cursor),
            root.path("has_more").asInt(0) == 1);
    }

    /** 发送文本消息；返回企微 msgid。errcode 非 0 抛出并由调用方转换为发送失败。 */
    public String sendText(ReceptionProperties.WecomRoute route, String externalUserId, String content,
                           String idempotencyKey) {
        ObjectNode body = MAPPER.createObjectNode();
        body.put("touser", externalUserId);
        body.put("msgtype", "text");
        body.putObject("text").put("content", content);
        if (StringUtils.hasText(idempotencyKey)) {
            body.put("msgid", toWeComMsgId(idempotencyKey));
        }
        String response = http.postJson(
            "https://qyapi.weixin.qq.com/cgi-bin/kf/send_msg?access_token=" + tokenService.token(route),
            body.toString());
        JsonNode root = parse(response);
        requireOk(root, "send_msg");
        return root.path("msgid").asText("");
    }

    /** 幂等键转企微 msgid：32 字符内原样使用（仅受限字符集），超长做确定性哈希截断，绝不静默丢弃。 */
    static String toWeComMsgId(String idempotencyKey) {
        if (idempotencyKey.length() <= MAX_MSG_ID_LENGTH && idempotencyKey.matches("[A-Za-z0-9_-]+")) {
            return idempotencyKey;
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(idempotencyKey.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 16);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is not available", impossible);
        }
    }

    public KfMessage toMessage(JsonNode node) {
        // origin: 3 = 客户发送；客服/系统消息不进入接待链路。
        if (node.path("origin").asInt(0) != 3) {
            return null;
        }
        String msgType = node.path("msgtype").asText("");
        if (!"text".equals(msgType)) {
            return null;
        }
        String content = node.path("text").path("content").asText("");
        String externalUserId = node.path("external_userid").asText("");
        String msgId = node.path("msgid").asText("");
        if (content.isBlank() || externalUserId.isBlank() || msgId.isBlank()) {
            return null;
        }
        return new KfMessage(msgId, externalUserId, content, "TEXT",
            node.path("send_time").asLong(System.currentTimeMillis() / 1000));
    }

    private JsonNode parse(String body) {
        try {
            return MAPPER.readTree(body == null ? "{}" : body);
        } catch (Exception invalid) {
            throw new IllegalStateException("wecom kf api returned invalid json");
        }
    }

    private void requireOk(JsonNode root, String api) {
        int errCode = root.path("errcode").asInt(0);
        if (errCode != 0) {
            throw new IllegalStateException("wecom " + api + " errcode=" + errCode
                + " errmsg=" + root.path("errmsg").asText(""));
        }
    }
}
