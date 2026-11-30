package org.ruoyi.nail.reception.channel.wecom;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 企业微信拉取游标的 Redis 持久化实现，避免后端重启或多实例部署时游标丢失导致重复拉取。
 * Redis 异常时自动降级到本地内存兜底。
 */
@Slf4j
@Primary
@Component
@ConditionalOnBean(StringRedisTemplate.class)
@RequiredArgsConstructor
public class RedisWecomCursorStore implements WecomCursorStore {

    private static final String KEY_PREFIX = "nail:reception:wecom:cursor:";
    private static final Duration CURSOR_TTL = Duration.ofDays(30);

    private final StringRedisTemplate redisTemplate;
    private final ConcurrentHashMap<String, String> fallback = new ConcurrentHashMap<>();

    @Override
    public String get(String routeKey) {
        if (routeKey == null || routeKey.isBlank()) {
            return null;
        }
        try {
            String value = redisTemplate.opsForValue().get(KEY_PREFIX + routeKey);
            if (value != null) {
                fallback.put(routeKey, value);
                return value;
            }
        } catch (RuntimeException failure) {
            log.warn("RedisWecomCursorStore get failed for routeKey={}, fallback to memory", routeKey);
        }
        return fallback.get(routeKey);
    }

    @Override
    public void set(String routeKey, String cursor) {
        if (routeKey == null || routeKey.isBlank()) {
            return;
        }
        String safe = cursor == null ? "" : cursor;
        fallback.put(routeKey, safe);
        try {
            redisTemplate.opsForValue().set(KEY_PREFIX + routeKey, safe, CURSOR_TTL);
        } catch (RuntimeException failure) {
            log.warn("RedisWecomCursorStore set failed for routeKey={}, kept in memory", routeKey);
        }
    }
}
