package org.ruoyi.nail.notification.service;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.notification.domain.NailNotification;
import org.ruoyi.nail.notification.mapper.NailNotificationMapper;
import org.springframework.stereotype.Service;

import java.util.List;

/** Consumer notification reads; marking read is naturally idempotent via the read_flag filter. */
@Service
@RequiredArgsConstructor
public class NotificationQueryService {

    private final NailNotificationMapper notifications;

    public List<NailNotification> list(String tenantId, Long consumerId, int limit) {
        return notifications.listByConsumer(tenantId, consumerId, Math.min(Math.max(limit, 1), 50));
    }

    public long unreadCount(String tenantId, Long consumerId) {
        Long count = notifications.unreadCount(tenantId, consumerId);
        return count == null ? 0L : count;
    }

    public int markRead(String tenantId, Long consumerId, List<Long> notificationIds, String requestId) {
        // requestId is accepted for API symmetry; read-marking dedupes through read_flag = 0 itself.
        if (notificationIds == null || notificationIds.isEmpty()) {
            return 0;
        }
        return notifications.markRead(tenantId, consumerId, notificationIds.stream().limit(100).toList());
    }
}
