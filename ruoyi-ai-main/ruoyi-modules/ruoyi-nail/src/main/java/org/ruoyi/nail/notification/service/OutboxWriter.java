package org.ruoyi.nail.notification.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.notification.domain.NailOutboxEvent;
import org.ruoyi.nail.notification.mapper.NailOutboxMapper;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Single write path for transactional outbox rows. Call inside the business transaction so the
 * event commits atomically with the state change; the dispatcher delivers it afterwards.
 */
@Component
@RequiredArgsConstructor
public class OutboxWriter {

    private final NailOutboxMapper mapper;
    private final ObjectMapper json;

    /** Idempotent per (tenant, eventType, bizKey) — duplicate events for the same key are rejected by the unique index. */
    public void append(String tenantId, String eventType, String bizKey, Object payload) {
        NailOutboxEvent event = new NailOutboxEvent();
        event.setId(IdWorker.getId());
        event.setTenantId(tenantId);
        event.setEventType(eventType);
        event.setBizKey(bizKey);
        try {
            event.setPayload(json.writeValueAsString(payload == null ? Map.of() : payload));
        } catch (Exception e) {
            throw new NailBusinessException(NailErrorCode.NOTIFICATION_OUTBOX_UNAVAILABLE);
        }
        try {
            mapper.insert(event);
        } catch (org.springframework.dao.DuplicateKeyException replayed) {
            // Same business key already enqueued; the state change is the idempotency boundary, not the event.
        }
    }
}
