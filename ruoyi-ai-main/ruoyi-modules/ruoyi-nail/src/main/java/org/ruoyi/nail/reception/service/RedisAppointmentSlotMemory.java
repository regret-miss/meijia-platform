package org.ruoyi.nail.reception.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * 会话槽位暂存的 Redis 实现。
 *
 * <p>key 按 租户+会话 隔离；TTL 与预约草稿一致（appointment-draft-ttl），
 * 避免客户中途放弃后残留过期槽位。反序列化失败按无快照处理（宁可重新追问，不可用脏数据下单）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RedisAppointmentSlotMemory implements AppointmentSlotMemory {

    private static final String KEY_PREFIX = "nail:reception:slot-snapshot:";

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final ReceptionProperties properties;

    @Override
    public void save(String tenantId, Long conversationId, AppointmentSlotSnapshot snapshot) {
        try {
            redisTemplate.opsForValue().set(key(tenantId, conversationId),
                objectMapper.writeValueAsString(snapshot), properties.getAppointmentDraftTtl());
        } catch (RuntimeException | java.io.IOException failure) {
            // 暂存失败不影响主流程：客户最多被多追问一次
            log.warn("Appointment slot snapshot save failed, tenantId={}, conversationId={}, type={}",
                tenantId, conversationId, failure.getClass().getSimpleName());
        }
    }

    @Override
    public AppointmentSlotSnapshot load(String tenantId, Long conversationId) {
        String json = redisTemplate.opsForValue().get(key(tenantId, conversationId));
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, AppointmentSlotSnapshot.class);
        } catch (java.io.IOException failure) {
            log.warn("Appointment slot snapshot parse failed, tenantId={}, conversationId={}",
                tenantId, conversationId);
            return null;
        }
    }

    @Override
    public void clear(String tenantId, Long conversationId) {
        redisTemplate.delete(key(tenantId, conversationId));
    }

    private static String key(String tenantId, Long conversationId) {
        return KEY_PREFIX + tenantId + ":" + conversationId;
    }
}
