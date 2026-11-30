package org.ruoyi.nail.ordermessage.controller;

import cn.dev33.satoken.annotation.SaIgnore;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.security.ConsumerWebConfiguration;
import org.ruoyi.nail.ordermessage.domain.NailOrderMessage;
import org.ruoyi.nail.ordermessage.service.ConversationService;
import org.ruoyi.nail.ordermessage.service.OrderMessageAttachmentStorage;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.storage.ImageMagic;
import org.ruoyi.nail.trade.service.OrderService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/** Consumer order-message polling endpoints; the principal always wins over client-supplied identity. */
@SaIgnore
@RestController
@RequestMapping("/open/nail")
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "nail.consumer", name = "enabled", havingValue = "true")
public class ConsumerOrderMessageController {

    private final ConversationService conversations;
    private final OrderMessageAttachmentStorage attachments;
    private final OrderService orders;

    @GetMapping("/orders/{orderId}/messages")
    public R<List<NailOrderMessage>> list(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @PathVariable long orderId,
        @RequestParam(defaultValue = "0") long afterMessageId,
        @RequestParam(defaultValue = "50") int limit) {
        return R.ok(conversations.listAfter(principal.tenantId(), orderId, ConversationService.TYPE_CONSUMER,
            principal.consumerId(), afterMessageId, limit));
    }

    @PostMapping("/orders/{orderId}/messages")
    public R<NailOrderMessage> send(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @PathVariable long orderId, @Valid @RequestBody SendBody body) {
        return R.ok(conversations.sendWithAttachments(principal.tenantId(), orderId,
            ConversationService.TYPE_CONSUMER, principal.consumerId(), body.clientMessageId(), body.body(),
            body.eventType(), body.attachmentKeys()));
    }

    /**
     * 会话附件上传（≤5MB JPEG/PNG）。对象键由服务端生成且内含 orderId，
     * 归属在"发送消息"与"读取附件"两处再次校验，客户端无法引用其他订单的对象。
     */
    @PostMapping("/orders/{orderId}/messages/attachments")
    public R<AttachmentFileView> uploadAttachment(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @RequestHeader("X-Request-Id") String requestId,
        @PathVariable long orderId,
        @RequestPart("file") MultipartFile file) {
        orders.requireOwned(principal.tenantId(), principal.consumerId(), orderId);
        byte[] bytes;
        try (var input = file.getInputStream()) {
            bytes = input.readNBytes(OrderMessageAttachmentStorage.MAX_BYTES + 1);
        } catch (java.io.IOException unreadable) {
            throw new NailBusinessException(NailErrorCode.ORDER_MESSAGE_INVALID);
        }
        var stored = attachments.upload(principal.tenantId(), orderId, bytes, file.getContentType());
        return R.ok(new AttachmentFileView(stored.fileKey(), stored.mediaType(), stored.sizeBytes(),
            stored.sha256()));
    }

    /** 附件读取：对象键从消息 payload 解析，客户端不传键，参与者校验后按订单前缀复核。 */
    @GetMapping("/orders/{orderId}/messages/{messageId}/attachments/{index}")
    public ResponseEntity<byte[]> readAttachment(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @PathVariable long orderId, @PathVariable long messageId, @PathVariable int index) {
        byte[] bytes = conversations.readAttachment(principal.tenantId(), orderId,
            ConversationService.TYPE_CONSUMER, principal.consumerId(), messageId, index);
        // 附件可能是 PNG，不能固定按 JPEG 下发；类型由字节内容判定，与上传时一致。
        String mediaType = ImageMagic.detect(bytes);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .contentType(mediaType == null ? MediaType.APPLICATION_OCTET_STREAM
                : MediaType.parseMediaType(mediaType))
            .header("X-Content-Type-Options", "nosniff")
            .body(bytes);
    }

    @GetMapping("/orders/{orderId}/messages/unread-count")
    public R<Long> unreadCount(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @PathVariable long orderId) {
        return R.ok(conversations.unreadCount(principal.tenantId(), orderId, ConversationService.TYPE_CONSUMER,
            principal.consumerId()));
    }

    @PostMapping("/orders/{orderId}/messages/read")
    public R<Map<String, Object>> markRead(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @RequestHeader("X-Request-Id") String requestId,
        @PathVariable long orderId, @Valid @RequestBody ReadBody body) {
        conversations.markRead(principal.tenantId(), orderId, ConversationService.TYPE_CONSUMER,
            principal.consumerId(), body.lastMessageId(), requestId);
        return R.ok(Map.of("orderId", orderId, "lastReadMessageId", body.lastMessageId()));
    }

    public record SendBody(@NotBlank @Size(max = 64) String clientMessageId,
        @Size(max = 2000) String body, String eventType,
        @Size(max = OrderMessageAttachmentStorage.MAX_PER_MESSAGE) List<@NotBlank String> attachmentKeys) {}
    public record ReadBody(@NotNull Long lastMessageId) {}
    public record AttachmentFileView(String fileKey, String mediaType, long sizeBytes, String sha256) {}
}
