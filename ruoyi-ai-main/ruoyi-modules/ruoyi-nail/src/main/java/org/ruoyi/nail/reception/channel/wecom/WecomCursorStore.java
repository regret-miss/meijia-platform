package org.ruoyi.nail.reception.channel.wecom;

/** sync_msg 游标存储；按路由隔离。多实例部署时替换为 Redis 实现（接口不变）。 */
public interface WecomCursorStore {

    String get(String routeKey);

    void set(String routeKey, String cursor);
}
