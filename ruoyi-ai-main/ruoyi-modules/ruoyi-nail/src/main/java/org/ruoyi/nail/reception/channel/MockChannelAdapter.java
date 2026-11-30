package org.ruoyi.nail.reception.channel;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class MockChannelAdapter implements ChannelAdapter {
    public static final String SIGNATURE_HEADER = "x-nail-mock-signature";

    private final ReceptionProperties properties;
    private final ObjectMapper objectMapper;
    private final Map<String, ChannelOutboundMessage> sent = new ConcurrentHashMap<>();

    public MockChannelAdapter(ReceptionProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    public String channelCode() {
        return "MOCK";
    }

    @Override
    public CallbackVerification verifyCallback(ChannelCallbackRequest request) {
        if (!properties.isEnabled() || !properties.isMockEnabled()) {
            return CallbackVerification.rejected("mock channel is disabled");
        }
        ReceptionProperties.MockRoute route = properties.getMockRoutes().get(request.routeKey());
        if (route == null || blank(route.getTenantId()) || blank(route.getSignature())) {
            return CallbackVerification.rejected("unknown callback route");
        }
        String supplied = request.headers().getOrDefault(SIGNATURE_HEADER, "");
        if (!constantTimeEquals(route.getSignature(), supplied)) {
            return CallbackVerification.rejected("signature mismatch");
        }
        return CallbackVerification.accepted(route.getTenantId().trim());
    }

    @Override
    public List<ChannelMessage> normalizeInbound(ChannelCallbackRequest request) {
        if (request.rawPayload() == null || request.rawPayload().length() > 65535) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_INPUT_INVALID, "渠道消息正文为空或过大");
        }
        MockInboundPayload payload;
        try {
            payload = objectMapper.readerFor(MockInboundPayload.class)
                .withoutFeatures(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .readValue(request.rawPayload());
        } catch (JsonProcessingException invalidJson) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_INPUT_INVALID, "渠道消息不是有效 JSON");
        }
        if (payload == null || blank(payload.externalMessageId()) || blank(payload.externalUserId())
            || blank(payload.content())) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_INPUT_INVALID, "渠道消息缺少必要字段");
        }
        String externalMessageId = limited(payload.externalMessageId(), 128, "外部消息标识");
        String externalUserId = limited(payload.externalUserId(), 128, "外部用户标识");
        String nickname = limited(nullToEmpty(payload.nickname()), 128, "用户昵称");
        String messageType = limited(blank(payload.messageType()) ? "TEXT" : payload.messageType(), 32, "消息类型")
            .toUpperCase();
        String content = limited(payload.content(), 4000, "消息内容");
        long timestamp = payload.receivedEpochMillis() == null ? System.currentTimeMillis()
            : payload.receivedEpochMillis();
        long fiveMinutesAhead = System.currentTimeMillis() + 300_000L;
        if (timestamp <= 0 || timestamp > fiveMinutesAhead) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_INPUT_INVALID, "消息时间不合法");
        }
        return List.of(new ChannelMessage(externalMessageId.trim(), externalUserId.trim(), nickname.trim(),
            messageType, content.trim(), request.rawPayload(), new Date(timestamp)));
    }

    @Override
    public SendResult send(ChannelOutboundMessage message) {
        ReceptionProperties.MockRoute route = properties.getMockRoutes().values().stream()
            .filter(candidate -> message.tenantId().equals(candidate.getTenantId()))
            .findFirst().orElse(null);
        if (route == null) {
            return SendResult.failed("mock route is not configured for tenant");
        }
        if (route.getSendDelayMs() > 0) {
            try {
                Thread.sleep(route.getSendDelayMs());
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return SendResult.failed("mock send interrupted");
            }
        }
        if (route.isSendFailure()) {
            return SendResult.failed("mock send failure");
        }
        sent.putIfAbsent(message.idempotencyKey(), message);
        return SendResult.sent("mock-out-" + message.messageId());
    }

    @Override
    public Optional<ChannelContact> fetchContact(String externalUserId) {
        return Optional.empty();
    }

    @Override
    public ChannelCapabilities capabilities() {
        return new ChannelCapabilities(true, false, false);
    }

    public List<ChannelOutboundMessage> sentMessages() {
        return List.copyOf(sent.values());
    }

    public void clearSentMessages() {
        sent.clear();
    }

    private static boolean constantTimeEquals(String expected, String actual) {
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
            actual.getBytes(StandardCharsets.UTF_8));
    }

    private static String limited(String value, int max, String label) {
        if (value == null || value.length() > max) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_INPUT_INVALID, label + "长度不合法");
        }
        return value;
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
