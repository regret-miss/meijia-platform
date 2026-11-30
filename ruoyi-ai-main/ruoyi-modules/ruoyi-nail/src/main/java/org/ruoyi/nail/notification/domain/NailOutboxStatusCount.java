package org.ruoyi.nail.notification.domain;

import lombok.Data;

/** Status histogram row for the outbox events page (PENDING/DISPATCHED/FAILED/DEAD). */
@Data
public class NailOutboxStatusCount {
    private String status;
    private long eventCount;
}