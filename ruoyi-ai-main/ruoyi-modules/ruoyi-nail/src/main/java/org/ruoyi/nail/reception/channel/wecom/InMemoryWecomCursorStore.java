package org.ruoyi.nail.reception.channel.wecom;

import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;

/** 进程内游标默认实现（P0 单实例）。多实例部署时以更高优先级 Bean（如 Redis 实现）覆盖。 */
@Component
public class InMemoryWecomCursorStore implements WecomCursorStore {

    private final ConcurrentHashMap<String, String> cursors = new ConcurrentHashMap<>();

    @Override
    public String get(String routeKey) {
        return cursors.get(routeKey);
    }

    @Override
    public void set(String routeKey, String cursor) {
        cursors.put(routeKey, cursor == null ? "" : cursor);
    }
}
