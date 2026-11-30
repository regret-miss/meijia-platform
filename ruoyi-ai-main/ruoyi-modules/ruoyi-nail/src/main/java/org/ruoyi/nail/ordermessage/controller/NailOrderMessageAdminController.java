package org.ruoyi.nail.ordermessage.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.ordermessage.domain.NailOrderMessage;
import org.ruoyi.nail.ordermessage.service.ConversationService;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Operator order-message endpoints; sender identity always comes from the admin session. */
@RestController
@RequestMapping("/nail/orders/{orderId}/messages")
@RequiredArgsConstructor
public class NailOrderMessageAdminController {

    private final ConversationService conversations;
    private final NailOperatorProvider operators;

    @GetMapping
    @SaCheckPermission("nail:order:query")
    public R<List<NailOrderMessage>> list(@PathVariable long orderId,
        @RequestParam(defaultValue = "0") long afterMessageId,
        @RequestParam(defaultValue = "50") int limit) {
        return R.ok(conversations.listAfter(TenantHelper.getTenantId(), orderId, ConversationService.TYPE_OPERATOR,
            operators.currentUserId(), afterMessageId, limit));
    }

    @PostMapping
    @SaCheckPermission("nail:order:message")
    public R<NailOrderMessage> send(@PathVariable long orderId, @Valid @RequestBody SendBody body) {
        return R.ok(conversations.send(TenantHelper.getTenantId(), orderId, ConversationService.TYPE_OPERATOR,
            operators.currentUserId(), body.clientMessageId(), body.body(), body.eventType(), null));
    }

    @PostMapping("/close")
    @SaCheckPermission("nail:order:message")
    public R<NailOrderMessage> close(@PathVariable long orderId,
        @Valid @RequestBody(required = false) CloseBody body) {
        return R.ok(conversations.close(TenantHelper.getTenantId(), orderId, operators.currentUserId(),
            body == null ? null : body.clientMessageId(), body == null ? null : body.reason()));
    }

    public record SendBody(@NotBlank @Size(max = 64) String clientMessageId,
        @Size(max = 2000) String body, String eventType) {}
    public record CloseBody(@Size(max = 64) String clientMessageId, @Size(max = 200) String reason) {}
}
