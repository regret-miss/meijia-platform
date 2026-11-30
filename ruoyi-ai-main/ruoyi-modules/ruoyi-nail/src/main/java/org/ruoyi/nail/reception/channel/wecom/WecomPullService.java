package org.ruoyi.nail.reception.channel.wecom;

import lombok.extern.slf4j.Slf4j;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.organization.service.TenantFeatureService;
import org.ruoyi.nail.reception.channel.ChannelMessage;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.service.AcceptedInbound;
import org.ruoyi.nail.reception.service.ReceptionInboxPersistence;
import org.ruoyi.nail.reception.service.ReceptionMessageDispatcher;
import org.ruoyi.nail.reception.observability.ReceptionMetrics;
import org.ruoyi.nail.shared.NailConstants;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * 企微消息拉取服务（pull 模型的核心）。
 * 设计约束（代码评审后确定）：
 * 1. 企微回调只做"通知"，回调线程内不做任何外呼——拉取在本服务异步执行，
 *    保证回调 5 秒内返回 success（否则企微超时重推形成风暴）；
 * 2. 游标只在"整批消息持久化成功之后"推进——持久化失败即抛出，游标不动，
 *    企微重推或下一次事件/定时兜底会用旧游标重拉，入站唯一键去重，实现 at-least-once；
 * 3. 单路由同时间只允许一个拉取在飞（inFlight 去重），积压由定时兜底扫出；
 * 4. 分页拉取有界（最多 5 页），防止单次拉取占用过久。
 */
@Slf4j
@Component
public class WecomPullService {

    static final String CHANNEL_CODE = WecomChannelAdapter.CHANNEL_CODE;
    private static final int MAX_PAGES = 5;

    private final ReceptionProperties properties;
    private final WecomCustomerServiceClient client;
    private final WecomCursorStore cursorStore;
    private final ReceptionInboxPersistence inboxPersistence;
    private final ReceptionMessageDispatcher dispatcher;
    private final TenantFeatureService featureService;
    private final ReceptionMetrics metrics;

    private final ThreadPoolExecutor pullExecutor = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
        new LinkedBlockingQueue<>(200), runnable -> {
        Thread thread = new Thread(runnable, "nail-wecom-pull");
        thread.setDaemon(true);
        return thread;
    }, new ThreadPoolExecutor.AbortPolicy());
    private final ConcurrentHashMap.KeySetView<String, Boolean> inFlight = ConcurrentHashMap.newKeySet();

    public WecomPullService(ReceptionProperties properties, WecomCustomerServiceClient client,
                            WecomCursorStore cursorStore, ReceptionInboxPersistence inboxPersistence,
                            ReceptionMessageDispatcher dispatcher, TenantFeatureService featureService,
                            ReceptionMetrics metrics) {
        this.properties = properties;
        this.client = client;
        this.cursorStore = cursorStore;
        this.inboxPersistence = inboxPersistence;
        this.dispatcher = dispatcher;
        this.featureService = featureService;
        this.metrics = metrics;
    }

    /** 优雅关闭：等待在飞拉取完成（游标仅在整批落库后推进，中断的批次由恢复机制重拉）。 */
    @jakarta.annotation.PreDestroy
    void shutdown() {
        pullExecutor.shutdown();
        try {
            if (!pullExecutor.awaitTermination(10, java.util.concurrent.TimeUnit.SECONDS)) {
                pullExecutor.shutdownNow();
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            pullExecutor.shutdownNow();
        }
    }

    /** 回调线程调用：非阻塞。同一路由已在拉取时直接返回（本次通知由在飞拉取覆盖）。 */
    public void requestPull(String tenantId, String routeKey, String callbackToken) {
        if (!inFlight.add(routeKey)) {
            metrics.event("wecom_pull_coalesced", tenantId);
            return;
        }
        try {
            pullExecutor.execute(() -> {
                try {
                    pull(tenantId, routeKey, callbackToken);
                } catch (RuntimeException failure) {
                    // 游标未推进：企微重推事件或定时兜底会用旧游标重拉，消息不丢。
                    log.warn("Wecom pull failed and will retry on next event or safety scan, routeKey={}, type={}",
                        routeKey, failure.getClass().getSimpleName());
                    metrics.event("wecom_pull_failed", tenantId);
                } finally {
                    inFlight.remove(routeKey);
                }
            });
        } catch (RejectedExecutionException saturated) {
            inFlight.remove(routeKey);
            metrics.event("wecom_pull_deferred", tenantId);
        }
    }

    void pull(String tenantId, String routeKey, String callbackToken) {
        ReceptionProperties.WecomRoute route = properties.getWecomRoutes().get(routeKey);
        if (route == null || tenantId == null || tenantId.isBlank()) {
            return;
        }
        boolean featureEnabled = TenantHelper.dynamic(tenantId,
            () -> featureService.isEnabled(tenantId, NailConstants.FEATURE_RECEPTION));
        if (!featureEnabled) {
            return;
        }
        String cursor = cursorStore.get(routeKey);
        for (int page = 0; page < MAX_PAGES; page++) {
            WecomCustomerServiceClient.SyncResult sync = client.syncMessages(route, callbackToken, cursor);
            List<ChannelMessage> messages = sync.customerMessages().stream()
                .map(message -> toChannelMessage(message))
                .toList();
            for (ChannelMessage message : messages) {
                AcceptedInbound accepted = TenantHelper.dynamic(tenantId,
                    () -> inboxPersistence.persistInbound(tenantId, CHANNEL_CODE, message));
                if (accepted.inserted()) {
                    try {
                        dispatcher.dispatch(tenantId, accepted.messageId());
                    } catch (RejectedExecutionException saturated) {
                        // 持久化已成功，恢复任务会重放派发。
                    }
                }
            }
            cursor = sync.nextCursor();
            cursorStore.set(routeKey, cursor);
            if (!sync.hasMore()) {
                return;
            }
        }
    }

    /** 定时兜底：事件丢失或上次拉取失败时，按当前游标补拉（空拉为常态，不产生副作用）。 */
    @Scheduled(fixedDelayString = "${nail.reception.wecom-pull-interval:PT60S}")
    public void safetyPull() {
        if (!properties.isWecomEnabled()) {
            return;
        }
        properties.getWecomRoutes().forEach((routeKey, route) -> {
            if (route.getTenantId() != null && !route.getTenantId().isBlank()) {
                requestPull(route.getTenantId(), routeKey, "");
            }
        });
    }

    static ChannelMessage toChannelMessage(WecomCustomerServiceClient.KfMessage message) {
        // C1 修复：raw_payload 是 MySQL json 列，必须写合法 JSON；解密 XML 不再重复落库（content 已含正文）。
        String rawPayload = "{\"channel\":\"WECOM\",\"msgId\":\"" + escape(message.msgId()) + "\"}";
        return new ChannelMessage(message.msgId(), message.externalUserId(), "", "TEXT",
            message.content(), rawPayload, new java.util.Date(message.sendTime() * 1000L));
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
