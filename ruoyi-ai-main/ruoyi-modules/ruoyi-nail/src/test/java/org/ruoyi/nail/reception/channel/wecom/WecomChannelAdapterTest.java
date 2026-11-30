package org.ruoyi.nail.reception.channel.wecom;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.nail.reception.channel.CallbackVerification;
import org.ruoyi.nail.reception.channel.ChannelCallbackRequest;
import org.ruoyi.nail.reception.channel.ChannelMessage;
import org.ruoyi.nail.reception.channel.ChannelOutboundMessage;
import org.ruoyi.nail.reception.channel.SendResult;
import org.ruoyi.nail.reception.config.ReceptionProperties;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class WecomChannelAdapterTest {

    private static final String AES_KEY = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQ";
    private static final String CORP_ID = "wwcorp1234567";
    private static final String ROUTE_KEY = "shop-main";

    @Mock
    private WecomCustomerServiceClient client;

    private ReceptionProperties properties;
    private WecomChannelAdapter adapter;

    @BeforeEach
    void setUp() {
        properties = new ReceptionProperties();
        properties.setWecomEnabled(true);
        ReceptionProperties.WecomRoute route = new ReceptionProperties.WecomRoute();
        route.setTenantId("tenant-a");
        route.setCorpId(CORP_ID);
        route.setToken("callback-token");
        route.setEncodingAesKey(AES_KEY);
        route.setKfSecret("kf-secret");
        properties.getWecomRoutes().put(ROUTE_KEY, route);
        adapter = new WecomChannelAdapter(properties, client);
    }

    @Test
    void signedEncryptedCallbackVerifiesToTenant() {
        String plainXml = "<xml><ToUserName><![CDATA[" + CORP_ID + "]]></ToUserName>"
            + "<Encrypt><![CDATA[ignored]]></Encrypt></xml>";
        String encrypt = WecomCrypto.encrypt(plainXml, AES_KEY, CORP_ID);
        String outer = "<xml><ToUserName><![CDATA[" + CORP_ID + "]]></ToUserName>"
            + "<Encrypt><![CDATA[" + encrypt + "]]></Encrypt></xml>";

        CallbackVerification verification = adapter.verifyCallback(callback(outer, "1700000000", "nonce-1"));

        assertTrue(verification.verified());
        assertEquals("tenant-a", verification.tenantId());
    }

    @Test
    void oversizedPayloadIsRejectedBeforeSignatureWork() {
        String oversized = "<xml>" + "x".repeat(70000) + "</xml>";
        Map<String, String> headers = new HashMap<>(Map.of("msg_signature", "x", "timestamp", "1", "nonce", "n"));
        assertFalse(adapter.verifyCallback(new ChannelCallbackRequest(ROUTE_KEY, headers, oversized)).verified());
    }

    @Test
    void tamperedSignatureOrForeignCorpIsRejected() {
        // 回包用其他 corpId 加密：验签可能通过，但解密 receiveId 校验必须拒绝。
        String foreignEncrypt = WecomCrypto.encrypt("<xml><ToUserName>ww-evil</ToUserName></xml>",
            AES_KEY, "ww-evil");
        String foreignOuter = "<xml><Encrypt><![CDATA[" + foreignEncrypt + "]]></Encrypt></xml>";
        assertFalse(adapter.verifyCallback(callback(foreignOuter, "1700000000", "nonce")).verified());

        // 签名被篡改：直接拒绝。
        String plainXml = "<xml><ToUserName><![CDATA[" + CORP_ID + "]]></ToUserName></xml>";
        String encrypt = WecomCrypto.encrypt(plainXml, AES_KEY, CORP_ID);
        String outer = "<xml><Encrypt><![CDATA[" + encrypt + "]]></Encrypt></xml>";
        Map<String, String> headers = new HashMap<>(Map.of("msg_signature", "bad", "timestamp", "1", "nonce", "n"));
        assertFalse(adapter.verifyCallback(new ChannelCallbackRequest(ROUTE_KEY, headers, outer)).verified());

        properties.setWecomEnabled(false);
        assertFalse(adapter.verifyCallback(callback(outer, "1700000000", "nonce")).verified());
    }

    @Test
    void kfEventIsDetectedAsPullWithCallbackToken() {
        String plainXml = "<xml><ToUserName><![CDATA[" + CORP_ID + "]]></ToUserName>"
            + "<MsgType><![CDATA[event]]></MsgType><Event><![CDATA[kf_msg_or_event]]></Event>"
            + "<Token><![CDATA[event-token-1]]></Token></xml>";
        String encrypt = WecomCrypto.encrypt(plainXml, AES_KEY, CORP_ID);
        String outer = "<xml><Encrypt><![CDATA[" + encrypt + "]]></Encrypt></xml>";

        assertEquals("event-token-1", adapter.inspectPullEvent(callback(outer, "1", "n")).orElse(""));
    }

    @Test
    void nonPullEventYieldsEmptyInspection() {
        String plainXml = "<xml><ToUserName><![CDATA[" + CORP_ID + "]]></ToUserName>"
            + "<FromUserName><![CDATA[wo-customer-1]]></FromUserName>"
            + "<CreateTime>1700000000</CreateTime><MsgType><![CDATA[text]]></MsgType>"
            + "<Content><![CDATA[你好]]></Content><MsgId>123456</MsgId></xml>";
        String encrypt = WecomCrypto.encrypt(plainXml, AES_KEY, CORP_ID);
        String outer = "<xml><Encrypt><![CDATA[" + encrypt + "]]></Encrypt></xml>";

        assertTrue(adapter.inspectPullEvent(callback(outer, "1", "n")).isEmpty());

        List<ChannelMessage> messages = adapter.normalizeInbound(callback(outer, "1", "n"));
        assertEquals(1, messages.size());
        assertEquals("123456", messages.get(0).externalMessageId());
        assertTrue(messages.get(0).rawPayload().startsWith("{"), "raw_payload 必须是合法 JSON（json 列）");
    }

    @Test
    void sendUsesKfSendMsgWithIdempotencyKeyAndMapsErrcode() {
        AtomicInteger tokenCalls = new AtomicInteger();
        AtomicReference<String> sentBody = new AtomicReference<>();
        WecomHttp http = new WecomHttp() {
            @Override
            public String get(String url) {
                tokenCalls.incrementAndGet();
                return "{\"access_token\":\"token-1\",\"expires_in\":7200}";
            }

            @Override
            public String postJson(String url, String jsonBody) {
                sentBody.set(jsonBody);
                assertTrue(url.contains("access_token=token-1"));
                return "{\"errcode\":0,\"msgid\":\"kf-out-1\"}";
            }
        };
        WecomCustomerServiceClient realClient = new WecomCustomerServiceClient(http, new WecomTokenService(http));
        WecomChannelAdapter realAdapter = new WecomChannelAdapter(properties, realClient);

        // 幂等键 35 字符（含雪花 ID 的真实长度），应被确定性截断为 32 位十六进制 msgid 而非静默丢弃。
        SendResult result = realAdapter.send(new ChannelOutboundMessage(
            60L, "tenant-a", "wo-customer", "TEXT", "明天 14:00 有空档",
            "appointment:1946857139228786689:24h"));

        assertTrue(result.success());
        assertEquals("kf-out-1", result.externalMessageId());
        assertTrue(sentBody.get().contains("\"msgid\":\"" + expectedHash("appointment:1946857139228786689:24h")
            + "\""));
        assertEquals(1, tokenCalls.get(), "token 应被缓存复用");
    }

    @Test
    void sendFailureIsConvertedToFailedResultWithSanitizedReason() {
        WecomHttp http = new WecomHttp() {
            @Override
            public String get(String url) {
                return "{\"access_token\":\"token-1\",\"expires_in\":7200}";
            }

            @Override
            public String postJson(String url, String jsonBody) {
                throw new IllegalStateException(
                    "wecom send_msg errcode=40008 errmsg=api unauthorized see https://qyapi.weixin.qq.com/x secret=abc");
            }
        };
        WecomCustomerServiceClient realClient = new WecomCustomerServiceClient(http, new WecomTokenService(http));
        WecomChannelAdapter realAdapter = new WecomChannelAdapter(properties, realClient);

        SendResult result = realAdapter.send(new ChannelOutboundMessage(
            60L, "tenant-a", "wo-customer", "TEXT", "回复内容", "reply-key-2"));

        assertFalse(result.success());
        assertTrue(result.failureReason().contains("40008"));
        assertFalse(result.failureReason().contains("https://"));
        assertFalse(result.failureReason().contains("secret=abc"));
    }

    @Test
    void unknownRouteOrDisabledChannelFailsFast() {
        assertFalse(adapter.send(new ChannelOutboundMessage(
            60L, "tenant-unknown", "wo-x", "TEXT", "hi", "k")).success());
        properties.setWecomEnabled(false);
        assertFalse(adapter.send(new ChannelOutboundMessage(
            60L, "tenant-a", "wo-x", "TEXT", "hi", "k")).success());
    }

    @Test
    void verifyEchoDecryptsAndReturnsPlainEcho() {
        String echo = "echo-plain-123";
        String encrypted = WecomCrypto.encrypt(echo, AES_KEY, CORP_ID);
        String signature = WecomCrypto.signature("callback-token", "1700000000", "nonce-9", encrypted);

        String decrypted = adapter.verifyEcho(ROUTE_KEY, signature, "1700000000", "nonce-9", encrypted);

        assertEquals(echo, decrypted);
        org.mockito.Mockito.verifyNoInteractions(client);
    }

    private static String expectedHash(String idempotencyKey) {
        return WecomCustomerServiceClient.toWeComMsgId(idempotencyKey);
    }

    private ChannelCallbackRequest callback(String payload, String timestamp, String nonce) {
        String signature = WecomCrypto.signature("callback-token", timestamp, nonce,
            extractEncrypt(payload));
        Map<String, String> headers = new HashMap<>();
        headers.put("msg_signature", signature);
        headers.put("timestamp", timestamp);
        headers.put("nonce", nonce);
        return new ChannelCallbackRequest(ROUTE_KEY, headers, payload);
    }

    private static String extractEncrypt(String payload) {
        int start = payload.indexOf("<Encrypt><![CDATA[") + "<Encrypt><![CDATA[".length();
        int end = payload.indexOf("]]></Encrypt>", start);
        return payload.substring(start, end);
    }
}
