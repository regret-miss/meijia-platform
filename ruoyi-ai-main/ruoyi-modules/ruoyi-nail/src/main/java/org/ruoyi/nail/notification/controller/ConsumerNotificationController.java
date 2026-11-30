package org.ruoyi.nail.notification.controller;

import cn.dev33.satoken.annotation.SaIgnore;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.security.ConsumerWebConfiguration;
import org.ruoyi.nail.notification.domain.NailNotification;
import org.ruoyi.nail.notification.service.NotificationQueryService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** Consumer in-app notification endpoints; the principal always wins over any client-supplied identity. */
@SaIgnore
@RestController
@RequestMapping("/open/nail/notifications")
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "nail.consumer", name = "enabled", havingValue = "true")
public class ConsumerNotificationController {

    private final NotificationQueryService notifications;

    @GetMapping
    public R<List<NailNotification>> list(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @RequestParam(defaultValue = "20") int limit) {
        return R.ok(notifications.list(principal.tenantId(), principal.consumerId(), limit));
    }

    @GetMapping("/unread-count")
    public R<Map<String, Long>> unreadCount(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal) {
        return R.ok(Map.of("unread", notifications.unreadCount(principal.tenantId(), principal.consumerId())));
    }

    @PostMapping("/read")
    public R<Map<String, Integer>> markRead(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @RequestHeader("X-Request-Id") String requestId,
        @Valid @RequestBody ReadBody body) {
        int updated = notifications.markRead(principal.tenantId(), principal.consumerId(),
            body.notificationIds(), requestId);
        return R.ok(Map.of("updated", updated));
    }

    public record ReadBody(@NotNull List<Long> notificationIds) {}
}
