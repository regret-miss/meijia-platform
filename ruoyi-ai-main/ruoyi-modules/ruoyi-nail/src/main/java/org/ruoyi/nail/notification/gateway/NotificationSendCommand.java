package org.ruoyi.nail.notification.gateway;

/**
 * Outbound payload for one notification channel. {@code orderNo} is denormalized for channels
 * whose message templates reference it directly (subscribe-message fields, SMS parameters);
 * {@code body} is the in-app text and is the fallback content elsewhere.
 */
public record NotificationSendCommand(String tenantId, Long notificationId, Long consumerId,
    String templateCode, String title, String body, String orderNo, String channel) {}
