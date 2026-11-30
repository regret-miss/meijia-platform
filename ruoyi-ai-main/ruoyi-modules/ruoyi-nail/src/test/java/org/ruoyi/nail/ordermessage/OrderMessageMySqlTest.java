package org.ruoyi.nail.ordermessage;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.ruoyi.nail.ordermessage.domain.NailOrderMessage;
import org.ruoyi.nail.ordermessage.service.ConversationService;
import org.ruoyi.nail.ordermessage.service.OrderMessageAttachmentStorage;
import org.ruoyi.nail.shared.exception.NailBusinessException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** High-risk conversation paths: idempotent resend, participant denial, event outbox, cursors, closing. */
@Tag("dev")
@EnabledIfSystemProperty(named = "nail.test.mysql", matches = "true")
class OrderMessageMySqlTest extends OrderMessageMySqlTestSupport {

    @BeforeEach
    void clean() {
        cleanData();
    }

    private NailOrderMessage sendChat(long orderId, long consumerId, String clientMessageId, String body) {
        return conversations.send(TENANT, orderId, ConversationService.TYPE_CONSUMER, consumerId,
            clientMessageId, body, null, null);
    }

    @Test
    void weakNetworkResendIsIdempotent() {
        long orderId = seedOrder(CONSUMER_A, "ord-resend-1");
        NailOrderMessage first = sendChat(orderId, CONSUMER_A, "cm-1", "你好，请问多久发货？");
        NailOrderMessage replay = sendChat(orderId, CONSUMER_A, "cm-1", "你好，请问多久发货？");
        assertEquals(first.getId(), replay.getId());
        assertEquals(1, count("nail_order_message"));
        assertEquals(1, count("nail_order_conversation"));
        // Reusing the client key for different content is a conflict, not a silent overwrite.
        NailBusinessException conflict = assertThrows(NailBusinessException.class,
            () -> sendChat(orderId, CONSUMER_A, "cm-1", "另一条内容"));
        assertEquals("NAIL_ORDER_MESSAGE_REQUEST_CONFLICT", conflict.getErrorCode().getCode());
        assertEquals(1, count("nail_order_message"));
    }

    @Test
    void nonParticipantDenied() {
        long orderId = seedOrder(CONSUMER_B, "ord-denied-1");
        NailBusinessException deniedRead = assertThrows(NailBusinessException.class,
            () -> conversations.listAfter(TENANT, orderId, ConversationService.TYPE_CONSUMER, CONSUMER_A, 0, 50));
        assertEquals("NAIL_ORDER_CONVERSATION_ACCESS_DENIED", deniedRead.getErrorCode().getCode());
        NailBusinessException deniedSend = assertThrows(NailBusinessException.class,
            () -> sendChat(orderId, CONSUMER_A, "cm-x", "偷偷发言"));
        assertEquals("NAIL_ORDER_CONVERSATION_ACCESS_DENIED", deniedSend.getErrorCode().getCode());
        NailBusinessException deniedRead1 = assertThrows(NailBusinessException.class,
            () -> conversations.unreadCount(TENANT, orderId, ConversationService.TYPE_CONSUMER, CONSUMER_A));
        assertEquals("NAIL_ORDER_CONVERSATION_ACCESS_DENIED", deniedRead1.getErrorCode().getCode());
        // Access is checked before any conversation row is created for the caller.
        assertEquals(0, count("nail_order_conversation"));
    }

    @Test
    void structuredEventWritesOutboxAndChatTextDoesNot() {
        long orderId = seedOrder(CONSUMER_A, "ord-outbox-1");
        seedAcceptedArtisan(orderId, 5100L, 7100L, "ob-1");
        NailOrderMessage approved = conversations.send(TENANT, orderId, ConversationService.TYPE_OPERATOR,
            OPERATOR, "evt-1", null, ConversationService.EVENT_REVISION_APPROVED, null);
        assertEquals(1, count("nail_outbox_event"));
        assertEquals("ORDER_REVISION_APPROVED", jdbc.queryForObject("SELECT event_type FROM nail_outbox_event", String.class));
        assertEquals(String.valueOf(approved.getId()), jdbc.queryForObject("SELECT biz_key FROM nail_outbox_event", String.class));
        sendChat(orderId, CONSUMER_A, "cm-2", "好的，辛苦了");
        assertEquals(1, count("nail_outbox_event"));
        assertEquals(2, count("nail_order_message"));
        // Consumer-side receive request also reaches the operator queue; sender-type mismatches are invalid.
        conversations.send(TENANT, orderId, ConversationService.TYPE_CONSUMER, CONSUMER_A, "evt-2", null,
            ConversationService.EVENT_CONFIRM_RECEIVE_NOTICE, null);
        assertEquals(2, count("nail_outbox_event"));
        assertEquals("ORDER_RECEIVE_REQUESTED",
            jdbc.queryForObject("SELECT event_type FROM nail_outbox_event WHERE biz_key <> ?",
                String.class, String.valueOf(approved.getId())));
        NailBusinessException wrongSender = assertThrows(NailBusinessException.class,
            () -> conversations.send(TENANT, orderId, ConversationService.TYPE_CONSUMER, CONSUMER_A, "evt-3",
                null, ConversationService.EVENT_REVISION_APPROVED, null));
        assertEquals("NAIL_ORDER_MESSAGE_INVALID", wrongSender.getErrorCode().getCode());
    }

    @Test
    void unreadCountsAndCursor() {
        long orderId = seedOrder(CONSUMER_A, "ord-unread-1");
        long artisanUser = seedAcceptedArtisan(orderId, 5200L, 7200L, "ur-1");
        long first = sendChat(orderId, CONSUMER_A, "cm-1", "第一条").getId();
        long second = sendChat(orderId, CONSUMER_A, "cm-2", "第二条").getId();
        sendChat(orderId, CONSUMER_A, "cm-3", "第三条");
        assertEquals(3, conversations.unreadCount(TENANT, orderId, ConversationService.TYPE_ARTISAN, artisanUser));
        conversations.markRead(TENANT, orderId, ConversationService.TYPE_ARTISAN, artisanUser, second, "request-read-1");
        assertEquals(1, conversations.unreadCount(TENANT, orderId, ConversationService.TYPE_ARTISAN, artisanUser));
        // An older cursor must never regress the high-water mark.
        conversations.markRead(TENANT, orderId, ConversationService.TYPE_ARTISAN, artisanUser, first, "request-read-2");
        assertEquals(1, conversations.unreadCount(TENANT, orderId, ConversationService.TYPE_ARTISAN, artisanUser));
        assertEquals(second, jdbc.queryForObject("SELECT last_read_message_id FROM nail_message_read_cursor", Long.class).longValue());
    }

    @Test
    void closedConversationRejectsSend() {
        long orderId = seedOrder(CONSUMER_A, "ord-close-1");
        conversations.close(TENANT, orderId, OPERATOR, "close-1", "订单已完成");
        assertEquals("CLOSED", jdbc.queryForObject("SELECT status FROM nail_order_conversation", String.class));
        assertEquals("订单已完成", jdbc.queryForObject("SELECT close_reason FROM nail_order_conversation", String.class));
        NailBusinessException consumerBlocked = assertThrows(NailBusinessException.class,
            () -> sendChat(orderId, CONSUMER_A, "cm-after", "还在吗？"));
        assertEquals("NAIL_ORDER_CONVERSATION_STATE_INVALID", consumerBlocked.getErrorCode().getCode());
        NailBusinessException operatorBlocked = assertThrows(NailBusinessException.class,
            () -> conversations.send(TENANT, orderId, ConversationService.TYPE_OPERATOR, OPERATOR, "evt-after",
                null, ConversationService.EVENT_REVISION_APPROVED, null));
        assertEquals("NAIL_ORDER_CONVERSATION_STATE_INVALID", operatorBlocked.getErrorCode().getCode());
        assertEquals(1, count("nail_order_message"));
        // Replaying the close with the same client key returns the original event instead of failing.
        NailOrderMessage replayed = conversations.close(TENANT, orderId, OPERATOR, "close-1", "订单已完成");
        assertEquals(1, count("nail_order_message"));
        assertEquals("CONVERSATION_CLOSED", replayed.getEventType());
        // CONVERSATION_CLOSED stays in-conversation; only the two confirmation events hit the outbox.
        assertEquals(0, count("nail_outbox_event"));
    }

    // ---------- 会话附件（B2b） ----------

    /**
     * 真实上传→按序读回：对象键后缀由内容决定，读回的是同一份字节。
     * 这条路径此前完全没有覆盖（OssFactory 是静态单例，测试无可替换点），现在走内存对象存储。
     */
    @Test
    void attachmentUploadAndReadRoundTripThroughTheObjectStore() throws Exception {
        long orderId = seedOrder(CONSUMER_A, "ord-attach-roundtrip");
        byte[] png = pngBytes();

        // 客户端把 part 类型发成 octet-stream 也必须能上传，且后缀按内容判定为 .png。
        var stored = attachments.upload(TENANT, orderId, png, "application/octet-stream");
        assertEquals("image/png", stored.mediaType());
        assertTrue(stored.fileKey().endsWith(".png"), stored.fileKey());
        assertTrue(stored.fileKey().startsWith(OrderMessageAttachmentStorage.orderPrefix(TENANT, orderId)));
        assertEquals(png.length, stored.sizeBytes());
        assertEquals(64, stored.sha256().length());
        assertTrue(STORE.contains(stored.fileKey()));
        assertEquals("image/png", STORE.mediaType(stored.fileKey()));

        // 附件消息按元数据读取：participant 校验 + 订单前缀复核之后才从对象存储取字节。
        NailOrderMessage message = conversations.sendWithAttachments(TENANT, orderId,
            ConversationService.TYPE_CONSUMER, CONSUMER_A, "cm-att-rt", "看这张", null,
            List.of(stored.fileKey()));
        assertArrayEquals(png, conversations.readAttachment(TENANT, orderId, ConversationService.TYPE_CONSUMER,
            CONSUMER_A, message.getId(), 0));

        // 非参与者读不到同一张图（先被参与者校验挡住，不触达对象存储）。
        NailBusinessException outsider = assertThrows(NailBusinessException.class,
            () -> conversations.readAttachment(TENANT, orderId, ConversationService.TYPE_CONSUMER, CONSUMER_B,
                message.getId(), 0));
        assertEquals("NAIL_ORDER_CONVERSATION_ACCESS_DENIED", outsider.getErrorCode().getCode());

        // 声明成另一种图片类型的字节仍然被拒，且不会在对象存储里留下任何东西。
        NailBusinessException mismatch = assertThrows(NailBusinessException.class,
            () -> attachments.upload(TENANT, orderId, png, "image/jpeg"));
        assertEquals("NAIL_ORDER_MESSAGE_INVALID", mismatch.getErrorCode().getCode());
        assertEquals(1, STORE.size());
    }

    /** 真实 PNG 字节：媒体类型由内容判定，所以测试不能用随便的字节数组代替。 */
    private static byte[] pngBytes() throws Exception {
        var image = new java.awt.image.BufferedImage(8, 8, java.awt.image.BufferedImage.TYPE_INT_RGB);
        var output = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(image, "png", output);
        return output.toByteArray();
    }

    @Test
    void attachmentKeysMustBelongToTheSameOrder() {
        long orderId = seedOrder(CONSUMER_A, "ord-attach-1");
        long otherOrderId = seedOrder(CONSUMER_A, "ord-attach-2");
        String ownKey = OrderMessageAttachmentStorage.orderPrefix(TENANT, orderId) + "abc123.jpg";
        String foreignKey = OrderMessageAttachmentStorage.orderPrefix(TENANT, otherOrderId) + "abc123.jpg";

        // 纯附件消息允许没有正文；描述符由服务端写入 payload。
        NailOrderMessage message = conversations.sendWithAttachments(TENANT, orderId,
            ConversationService.TYPE_CONSUMER, CONSUMER_A, "cm-att-1", null, null, List.of(ownKey));
        assertNull(message.getBody());
        assertNotNull(message.getPayload());
        assertTrue(message.getPayload().contains(ownKey));
        assertEquals(1, count("nail_order_message"));

        // 跨订单的键必须被拒，否则消费者能引用别人的对象。
        NailBusinessException foreign = assertThrows(NailBusinessException.class,
            () -> conversations.sendWithAttachments(TENANT, orderId, ConversationService.TYPE_CONSUMER, CONSUMER_A,
                "cm-att-2", "看这张", null, List.of(foreignKey)));
        assertEquals("NAIL_ORDER_MESSAGE_INVALID", foreign.getErrorCode().getCode());

        // 跨域键（例如售后举证的键）同样被拒。
        NailBusinessException crossDomain = assertThrows(NailBusinessException.class,
            () -> conversations.sendWithAttachments(TENANT, orderId, ConversationService.TYPE_CONSUMER, CONSUMER_A,
                "cm-att-3", "售后图", null, List.of("nail/aftersale/tenant-a/20260916/abc.jpg")));
        assertEquals("NAIL_ORDER_MESSAGE_INVALID", crossDomain.getErrorCode().getCode());

        // 超过单条消息附件上限被拒。
        NailBusinessException tooMany = assertThrows(NailBusinessException.class,
            () -> conversations.sendWithAttachments(TENANT, orderId, ConversationService.TYPE_CONSUMER, CONSUMER_A,
                "cm-att-4", "多图", null, List.of(ownKey, ownKey, ownKey, ownKey)));
        assertEquals("NAIL_ORDER_MESSAGE_INVALID", tooMany.getErrorCode().getCode());
        assertEquals(1, count("nail_order_message"));
    }

    @Test
    void forgedPayloadAttachmentKeyCannotBeRead() {
        long orderId = seedOrder(CONSUMER_A, "ord-attach-3");
        conversations.send(TENANT, orderId, ConversationService.TYPE_CONSUMER, CONSUMER_A, "cm-real", "在吗", null, null);
        long conversationId = jdbc.queryForObject(
            "SELECT id FROM nail_order_conversation WHERE order_id = ?", Long.class, orderId);
        // 绕过发送校验直接写一条含伪造对象键的消息（指向另一个订单的键）。
        String forged = OrderMessageAttachmentStorage.orderPrefix(TENANT, 999_999L) + "forged.jpg";
        jdbc.update("""
            INSERT INTO nail_order_message (id, tenant_id, conversation_id, sender_type, sender_id,
            client_message_id, payload)
            VALUES (9101, ?, ?, 'CONSUMER', ?, 'cm-forged', ?)
            """, TENANT, conversationId, CONSUMER_A,
            "{\"attachments\":[{\"fileKey\":\"" + forged + "\"}]}");

        // 读取必须在触碰对象存储之前就按订单前缀拒绝。
        NailBusinessException rejected = assertThrows(NailBusinessException.class,
            () -> conversations.readAttachment(TENANT, orderId, ConversationService.TYPE_CONSUMER, CONSUMER_A, 9101L, 0));
        assertEquals("NAIL_ORDER_MESSAGE_INVALID", rejected.getErrorCode().getCode());

        NailBusinessException badIndex = assertThrows(NailBusinessException.class,
            () -> conversations.readAttachment(TENANT, orderId, ConversationService.TYPE_CONSUMER, CONSUMER_A, 9101L, 5));
        assertEquals("NAIL_ORDER_MESSAGE_INVALID", badIndex.getErrorCode().getCode());

        // 非参与者先被挡在参与者校验上。
        NailBusinessException outsider = assertThrows(NailBusinessException.class,
            () -> conversations.readAttachment(TENANT, orderId, ConversationService.TYPE_CONSUMER, CONSUMER_B, 9101L, 0));
        assertEquals("NAIL_ORDER_CONVERSATION_ACCESS_DENIED", outsider.getErrorCode().getCode());
    }
}
