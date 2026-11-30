package org.ruoyi.nail.reception.service;

import lombok.extern.slf4j.Slf4j;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.observability.ReceptionMetrics;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 租户级限流器：排队深度上限 + 并发运行数上限。
 *
 * <p>并发超限不再是静默丢弃——任务延迟重投（退避上限 2s），超过
 * {@code limiter-retry-max-attempts} 次后显式丢弃并告警，仍由
 * {@code ReceptionRecoveryJob} 的租约兜底覆盖。租户状态按
 * {@code limiter-state-idle-ttl} 空闲淘汰，防止租户数增长导致内存泄漏。</p>
 */
@Slf4j
@Component
public class ReceptionTenantLimiter {
    private static final int SWEEP_INTERVAL = 256;
    private static final long RETRY_BASE_DELAY_MS = 200L;
    private static final long RETRY_MAX_DELAY_MS = 2000L;

    private final ReceptionProperties properties;
    private final ReceptionMetrics metrics;
    private final ScheduledExecutorService scheduler;
    private final ConcurrentHashMap<String, TenantState> states = new ConcurrentHashMap<>();
    private final AtomicInteger submitSequence = new AtomicInteger();

    @Autowired
    public ReceptionTenantLimiter(ReceptionProperties properties, ReceptionMetrics metrics) {
        this(properties, metrics, newScheduler());
    }

    /** 包内可见构造：测试可注入自定义调度器以获得确定性时序。 */
    ReceptionTenantLimiter(ReceptionProperties properties, ReceptionMetrics metrics,
                           ScheduledExecutorService scheduler) {
        this.properties = properties;
        this.metrics = metrics;
        this.scheduler = scheduler;
    }

    @jakarta.annotation.PreDestroy
    void shutdown() {
        scheduler.shutdownNow();
    }

    public void submit(String tenantId, Executor executor, Runnable task) {
        TenantState state = states.computeIfAbsent(tenantId, ignored -> {
            TenantState created = new TenantState();
            created.gauges = metrics.bindTenantState(tenantId, created.queued, created.active);
            return created;
        });
        state.touch();
        maybeSweep();
        long queuedAt = System.nanoTime();
        int queued = state.queued.incrementAndGet();
        if (queued > properties.getMaxQueuedMessagesPerTenant()) {
            state.queued.decrementAndGet();
            metrics.event("tenant_queue_rejected", tenantId);
            throw new RejectedExecutionException("tenant reception queue limit reached");
        }
        try {
            executor.execute(() -> run(tenantId, state, queuedAt, task, 0));
        } catch (RuntimeException failure) {
            state.queued.decrementAndGet();
            metrics.event("executor_rejected", tenantId);
            throw failure;
        }
    }

    private void run(String tenantId, TenantState state, long queuedAt, Runnable task, int attempts) {
        state.queued.decrementAndGet();
        state.touch();
        metrics.duration("queue_wait", tenantId, System.nanoTime() - queuedAt);
        if (state.active.incrementAndGet() > properties.getMaxConcurrentRunsPerTenant()) {
            state.active.decrementAndGet();
            if (attempts + 1 >= properties.getLimiterRetryMaxAttempts()) {
                metrics.event("tenant_concurrency_dropped", tenantId);
                log.warn("Tenant concurrency limit exceeded after {} attempts, message dropped, tenantId={}",
                    attempts + 1, tenantId);
                return;
            }
            // 延迟重投：排队深度短暂 +1 保持 gauge 准确，重投线程执行时再释放
            metrics.event("tenant_concurrency_deferred", tenantId);
            state.queued.incrementAndGet();
            long delayMs = Math.min(RETRY_BASE_DELAY_MS * (attempts + 1), RETRY_MAX_DELAY_MS);
            scheduler.schedule(() -> run(tenantId, state, System.nanoTime(), task, attempts + 1),
                delayMs, TimeUnit.MILLISECONDS);
            return;
        }
        long startedAt = System.nanoTime();
        try {
            task.run();
        } finally {
            metrics.duration("message_processing", tenantId, System.nanoTime() - startedAt);
            state.active.decrementAndGet();
        }
    }

    /** 摊销式空闲淘汰：每 256 次提交检查一次，移除无排队、无活跃且超时未访问的租户状态及其 gauge。 */
    private void maybeSweep() {
        if ((submitSequence.incrementAndGet() & (SWEEP_INTERVAL - 1)) != 0) {
            return;
        }
        long cutoff = System.nanoTime() - properties.getLimiterStateIdleTtl().toNanos();
        List<Map.Entry<String, TenantState>> idle = new ArrayList<>();
        states.forEach((key, state) -> {
            if (state.queued.get() == 0 && state.active.get() == 0
                && state.lastActiveNanos() < cutoff) {
                idle.add(Map.entry(key, state));
            }
        });
        for (Map.Entry<String, TenantState> entry : idle) {
            if (states.remove(entry.getKey(), entry.getValue())) {
                metrics.unbindTenantState(entry.getValue().gauges);
            }
        }
    }

    private static ScheduledExecutorService newScheduler() {
        return Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "nail-tenant-limiter");
            thread.setDaemon(true);
            return thread;
        });
    }

    private static final class TenantState {
        private final AtomicInteger queued = new AtomicInteger();
        private final AtomicInteger active = new AtomicInteger();
        private final AtomicLong lastActiveNanos = new AtomicLong(System.nanoTime());
        private volatile ReceptionMetrics.TenantStateGauges gauges;

        void touch() {
            lastActiveNanos.set(System.nanoTime());
        }

        long lastActiveNanos() {
            return lastActiveNanos.get();
        }
    }
}