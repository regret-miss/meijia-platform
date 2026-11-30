package org.ruoyi.nail.ordermessage.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.notification.service.OutboxWriter;
import org.ruoyi.nail.ordermessage.domain.NailMessageReadCursor;
import org.ruoyi.nail.ordermessage.domain.NailOrderConversation;
import org.ruoyi.nail.ordermessage.domain.NailOrderMessage;
import org.ruoyi.nail.ordermessage.mapper.NailOrderConversationMapper;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Order-scoped conversation between the consumer, the accepted artisan and operators. The
 * database is the fact source in P0: clients poll with an afterMessageId cursor. Chat lines are
 * plain rows; structured confirmation events may carry outbox side effects. Every send is
 * idempotent on (tenant, conversation, sender_type, sender_id, client_message_id).
 */
@Service
@RequiredArgsConstructor
public class ConversationService {

    public static final String TYPE_CONSUMER = "CONSUMER";
    public static final String TYPE_ARTISAN = "ARTISAN";
    public static final String TYPE_OPERATOR = "OPERATOR";

    public static final String STATUS_OPEN = "OPEN";
    public static final String STATUS_CLOSED = "CLOSED";

    public static final String EVENT_DESIGN_REVISION_REQUEST = "DESIGN_REVISION_REQUEST";
    public static final String EVENT_REVISION_APPROVED = "REVISION_APPROVED";
    public static final String EVENT_CONFIRM_RECEIVE_NOTICE = "CONFIRM_RECEIVE_NOTICE";
    public static final String EVENT_CONVERSATION_CLOSED = "CONVERSATION_CLOSED";

    private static final int MAX_BODY_LENGTH = 2000;
    private static final int MAX_CLIENT_MESSAGE_ID_LENGTH = 64;

    private final NailOrderConversationMapper conversations;
    private final OutboxWriter outbox;
    private final OrderMessageAttachmentStorage attachments;
    private final ObjectMapper json;

    /** Creates the conversation on first touch; concurrent creators converge on the same row. */
    @Transactional(rollbackFor = Exception.class)
    public NailOrderConversation ensureConversation(String tenantId, Long orderId) {
        NailOrderConversation existing = conversations.find(tenantId, orderId);
        if (existing != null) return existing;
        NailOrderConversationMapper.OrderContext order = conversations.findOrderContext(tenantId, orderId);
        if (order == null) throw new NailBusinessException(NailErrorCode.TRADE_ORDER_NOT_FOUND);
        NailOrderConversation conversation = new NailOrderConversation();
        conversation.setId(IdWorker.getId());
        conversation.setTenantId(tenantId);
        conversation.setOrderId(orderId);
        conversation.setConsumerId(order.getConsumerId());
        conversation.setArtisanId(conversations.findAcceptedArtisanUserId(tenantId, orderId));
        conversation.setStatus(STATUS_OPEN);
        try {
            conversations.insert(conversation);
        } catch (DuplicateKeyException raced) {
            // Locking current read bypasses the REPEATABLE READ snapshot, which may predate the winner's commit.
            return conversations.findForUpdate(tenantId, orderId);
        }
        return conversation;
    }

    @Transactional(rollbackFor = Exception.class)
    public NailOrderMessage send(String tenantId, Long orderId, String senderType, Long senderId,
        String clientMessageId, String body, String eventType, String payloadJson) {
        return doSend(tenantId, orderId, senderType, senderId, clientMessageId, body, eventType, payloadJson, null);
    }

    /**
     * 带附件的发送。附件键必须是本订单已上传的键（对象键前缀内含 orderId），
     * payload 由服务端组装，客户端无法注入任意对象键；文本与附件可以同时存在，
     * 也允许只有附件没有文本的图片消息。
     */
    @Transactional(rollbackFor = Exception.class)
    public NailOrderMessage sendWithAttachments(String tenantId, Long orderId, String senderType, Long senderId,
        String clientMessageId, String body, String eventType, List<String> attachmentKeys) {
        List<String> owned = attachments.requireOwnedKeys(tenantId, orderId, attachmentKeys);
        return send(tenantId, orderId, senderType, senderId, clientMessageId, body, eventType,
            owned.isEmpty() ? null : attachmentsPayload(owned));
    }

    /**
     * 读取消息附件字节。对象键从消息自身的 payload 解析，客户端自始至终不传对象键；
     * 先做参与者校验，再按订单前缀校验键归属，最后才读私有 OSS。
     */
    public byte[] readAttachment(String tenantId, Long orderId, String readerType, Long readerId,
        Long messageId, int index) {
        requireParticipant(tenantId, orderId, readerType, readerId);
        NailOrderConversation conversation = conversations.find(tenantId, orderId);
        NailOrderMessage message = messageId == null ? null : conversations.findMessage(tenantId, messageId);
        if (conversation == null || message == null
            || !conversation.getId().equals(message.getConversationId())) {
            throw new NailBusinessException(NailErrorCode.ORDER_MESSAGE_INVALID);
        }
        List<String> keys = attachmentKeysOf(message.getPayload());
        if (index < 0 || index >= keys.size()) {
            throw new NailBusinessException(NailErrorCode.ORDER_MESSAGE_INVALID);
        }
        String fileKey = keys.get(index);
        attachments.requireOwnedKey(tenantId, orderId, fileKey);
        return attachments.read(fileKey);
    }

    private String attachmentsPayload(List<String> fileKeys) {
        try {
            return json.writeValueAsString(Map.of("attachments",
                fileKeys.stream().map(fileKey -> Map.of("fileKey", fileKey)).toList()));
        } catch (Exception failure) {
            throw new IllegalStateException("Cannot serialize order message attachments", failure);
        }
    }

    /** payload 结构异常时按"无附件"处理，不把畸形 JSON 变成 500。 */
    private List<String> attachmentKeysOf(String payloadJson) {
        if (payloadJson == null || payloadJson.isBlank()) return List.of();
        try {
            JsonNode node = json.readTree(payloadJson).path("attachments");
            if (!node.isArray()) return List.of();
            List<String> keys = new ArrayList<>();
            node.forEach(item -> {
                String fileKey = item.path("fileKey").asText("");
                if (!fileKey.isBlank()) keys.add(fileKey);
            });
            return keys;
        } catch (Exception malformed) {
            return List.of();
        }
    }

    /** Operator close is the CONVERSATION_CLOSED structured event plus a conditional OPEN→CLOSED flip. */
    @Transactional(rollbackFor = Exception.class)
    public NailOrderMessage close(String tenantId, Long orderId, Long operatorId,
        String clientMessageId, String reason) {
        String clientKey = clientMessageId == null || clientMessageId.isBlank()
            ? "CLOSE-" + IdWorker.getId() : clientMessageId;
        return doSend(tenantId, orderId, TYPE_OPERATOR, operatorId, clientKey, null,
            EVENT_CONVERSATION_CLOSED, null, reason);
    }

    private NailOrderMessage doSend(String tenantId, Long orderId, String senderType, Long senderId,
        String clientMessageId, String body, String eventType, String payloadJson, String closeReason) {
        validateContent(senderType, senderId, clientMessageId, body, eventType, payloadJson != null);
        requireParticipant(tenantId, orderId, senderType, senderId);
        NailOrderConversation conversation = ensureConversation(tenantId, orderId);
        if (!STATUS_OPEN.equals(conversation.getStatus())) {
            // A resent send/close after closing must replay the original message, not fail.
            NailOrderMessage replayed = conversations.findMessageForUpdate(tenantId, conversation.getId(),
                senderType, senderId, clientMessageId);
            if (replayed != null && sameContent(replayed, body, eventType)) return replayed;
            throw new NailBusinessException(NailErrorCode.ORDER_CONVERSATION_STATE_INVALID);
        }

        NailOrderMessage message = new NailOrderMessage();
        message.setId(IdWorker.getId());
        message.setTenantId(tenantId);
        message.setConversationId(conversation.getId());
        message.setSenderType(senderType);
        message.setSenderId(senderId);
        message.setClientMessageId(clientMessageId);
        message.setEventType(eventType);
        message.setBody(body);
        message.setPayload(payloadJson);
        try {
            conversations.insertMessage(message);
        } catch (DuplicateKeyException raced) {
            NailOrderMessage existing = conversations.findMessageForUpdate(tenantId, conversation.getId(),
                senderType, senderId, clientMessageId);
            if (existing != null && sameContent(existing, body, eventType)) return existing;
            throw new NailBusinessException(NailErrorCode.ORDER_MESSAGE_REQUEST_CONFLICT);
        }
        if (EVENT_CONVERSATION_CLOSED.equals(eventType)) {
            // The losing racer rolls back its event message with the thrown exception.
            if (conversations.close(tenantId, conversation.getId(), closeReason) != 1) {
                throw new NailBusinessException(NailErrorCode.ORDER_CONVERSATION_STATE_INVALID);
            }
        } else {
            appendEventOutbox(tenantId, orderId, conversation, message, eventType);
        }
        return message;
    }

    public List<NailOrderMessage> listAfter(String tenantId, Long orderId, String readerType, Long readerId,
        long afterMessageId, int limit) {
        requireParticipant(tenantId, orderId, readerType, readerId);
        NailOrderConversation conversation = conversations.find(tenantId, orderId);
        if (conversation == null) return List.of();
        int safeLimit = Math.min(Math.max(limit, 1), 200);
        // P0 polling cursor (afterMessageId); a realtime push fan-out (WebSocket/SSE) would hook in here.
        return conversations.messagesAfter(tenantId, conversation.getId(), afterMessageId, safeLimit);
    }

    @Transactional(rollbackFor = Exception.class)
    public void markRead(String tenantId, Long orderId, String readerType, Long readerId,
        Long lastMessageId, String requestId) {
        requireParticipant(tenantId, orderId, readerType, readerId);
        if (lastMessageId == null || lastMessageId < 0) {
            throw new NailBusinessException(NailErrorCode.ORDER_MESSAGE_INVALID);
        }
        NailOrderConversation conversation = conversations.find(tenantId, orderId);
        if (conversation == null) return;
        int updated = conversations.advanceCursor(tenantId, conversation.getId(), readerType, readerId, lastMessageId);
        if (updated == 0) {
            NailMessageReadCursor cursor = new NailMessageReadCursor();
            cursor.setId(IdWorker.getId());
            cursor.setTenantId(tenantId);
            cursor.setConversationId(conversation.getId());
            cursor.setReaderType(readerType);
            cursor.setReaderId(readerId);
            cursor.setLastReadMessageId(lastMessageId);
            try {
                conversations.insertCursor(cursor);
            } catch (DuplicateKeyException raced) {
                conversations.advanceCursor(tenantId, conversation.getId(), readerType, readerId, lastMessageId);
            }
        }
    }

    public long unreadCount(String tenantId, Long orderId, String readerType, Long readerId) {
        requireParticipant(tenantId, orderId, readerType, readerId);
        NailOrderConversation conversation = conversations.find(tenantId, orderId);
        if (conversation == null) return 0;
        NailMessageReadCursor cursor = conversations.findCursor(tenantId, conversation.getId(), readerType, readerId);
        long afterId = cursor == null ? 0 : cursor.getLastReadMessageId();
        return conversations.countAfter(tenantId, conversation.getId(), afterId);
    }

    private void validateContent(String senderType, Long senderId, String clientMessageId, String body,
        String eventType, boolean hasAttachments) {
        boolean knownActor = TYPE_CONSUMER.equals(senderType) || TYPE_ARTISAN.equals(senderType)
            || TYPE_OPERATOR.equals(senderType);
        boolean validKey = clientMessageId != null && !clientMessageId.isBlank()
            && clientMessageId.length() <= MAX_CLIENT_MESSAGE_ID_LENGTH
            // The column is CHARACTER SET ascii; reject exotic input as 422 instead of a driver error.
            && clientMessageId.chars().allMatch(c -> c >= 1 && c < 127);
        boolean validBody = body == null || body.length() <= MAX_BODY_LENGTH;
        if (!knownActor || !validKey || senderId == null || !validBody) {
            throw new NailBusinessException(NailErrorCode.ORDER_MESSAGE_INVALID);
        }
        if (eventType == null) {
            // 纯附件消息（图片）允许没有正文，但不能既无正文又无附件。
            if ((body == null || body.isBlank()) && !hasAttachments) {
                throw new NailBusinessException(NailErrorCode.ORDER_MESSAGE_INVALID);
            }
            return;
        }
        // Structured events never carry chat text and are sender-restricted.
        boolean consumerEvent = EVENT_DESIGN_REVISION_REQUEST.equals(eventType)
            || EVENT_CONFIRM_RECEIVE_NOTICE.equals(eventType);
        boolean operatorEvent = EVENT_REVISION_APPROVED.equals(eventType)
            || EVENT_CONVERSATION_CLOSED.equals(eventType);
        boolean allowed = consumerEvent && TYPE_CONSUMER.equals(senderType)
            || operatorEvent && TYPE_OPERATOR.equals(senderType);
        if (!allowed || body != null) throw new NailBusinessException(NailErrorCode.ORDER_MESSAGE_INVALID);
    }

    private void appendEventOutbox(String tenantId, Long orderId, NailOrderConversation conversation,
        NailOrderMessage message, String eventType) {
        String bizKey = String.valueOf(message.getId());
        Map<String, Object> payload = new HashMap<>();
        payload.put("orderId", orderId);
        payload.put("conversationId", conversation.getId());
        payload.put("messageId", message.getId());
        if (EVENT_REVISION_APPROVED.equals(eventType)) {
            outbox.append(tenantId, "ORDER_REVISION_APPROVED", bizKey, payload);
        } else if (EVENT_CONFIRM_RECEIVE_NOTICE.equals(eventType)) {
            outbox.append(tenantId, "ORDER_RECEIVE_REQUESTED", bizKey, payload);
        }
        // DESIGN_REVISION_REQUEST and chat lines stay in-conversation only to avoid outbox noise.
    }

    /** Non-participants and cross-consumer readers are rejected before any conversation row is touched. */
    private void requireParticipant(String tenantId, Long orderId, String readerType, Long readerId) {
        NailOrderConversationMapper.OrderContext order = conversations.findOrderContext(tenantId, orderId);
        if (order == null) throw new NailBusinessException(NailErrorCode.TRADE_ORDER_NOT_FOUND);
        boolean participant = switch (readerType == null ? "" : readerType) {
            case TYPE_CONSUMER -> readerId != null && readerId.equals(order.getConsumerId());
            case TYPE_ARTISAN -> readerId != null
                && readerId.equals(conversations.findAcceptedArtisanUserId(tenantId, orderId));
            case TYPE_OPERATOR -> true;
            default -> false;
        };
        if (!participant) throw new NailBusinessException(NailErrorCode.ORDER_CONVERSATION_ACCESS_DENIED);
    }

    private boolean sameContent(NailOrderMessage existing, String body, String eventType) {
        return Objects.equals(existing.getBody(), body) && Objects.equals(existing.getEventType(), eventType);
    }
}
