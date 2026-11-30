package org.ruoyi.nail.notification.gateway;

/**
 * Controlled skip: the consumer cannot receive this channel at all (no phone, no OpenID, not
 * subscribed). Marks the delivery SKIPPED — final, never retried — unlike a generic failure.
 */
public class NotificationSkipException extends RuntimeException {

    public NotificationSkipException(String reason) {
        super(reason);
    }
}
