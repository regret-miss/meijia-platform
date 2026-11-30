package org.ruoyi.nail.notification.gateway;

/**
 * One outbound notification channel (SMS, WECHAT_SUBSCRIBE). Implementations throw on transient
 * failure so the dispatcher's outbox backoff drives retries; a {@code NotificationSkipException}
 * means the consumer cannot receive this channel at all (no contact, unsubscribed) and the
 * delivery is final. Gateways must be idempotent-enough to tolerate one replay after a partial
 * batch failure — the dispatcher also checks the persisted delivery row first.
 */
public interface NotificationChannelGateway {

    boolean supports(String channel);

    void send(NotificationSendCommand command);
}
