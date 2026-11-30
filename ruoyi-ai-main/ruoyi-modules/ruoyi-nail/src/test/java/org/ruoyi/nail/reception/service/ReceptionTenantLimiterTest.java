package org.ruoyi.nail.reception.service;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.observability.ReceptionMetrics;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("dev")
class ReceptionTenantLimiterTest {
    @Test
    void oneTenantQueueLimitDoesNotConsumeAnotherTenantsAllowance() {
        ReceptionProperties properties = new ReceptionProperties();
        properties.setMaxQueuedMessagesPerTenant(1);
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        ReceptionTenantLimiter limiter = new ReceptionTenantLimiter(properties, new ReceptionMetrics(registry));
        Executor holdingExecutor = ignored -> { };

        limiter.submit("tenant-a", holdingExecutor, () -> { });
        assertThrows(RejectedExecutionException.class,
            () -> limiter.submit("tenant-a", holdingExecutor, () -> { }));
        limiter.submit("tenant-b", holdingExecutor, () -> { });

        assertEquals(1D, registry.get("nail.reception.events")
            .tags("event", "tenant_queue_rejected", "tenant", "tenant-a").counter().count());
        assertEquals(1D, registry.get("nail.reception.tenant.queue.depth")
            .tag("tenant", "tenant-b").gauge().value());
    }

    @Test
    void concurrencyLimitDefersTaskInsteadOfSilentlyDroppingIt() throws Exception {
        ReceptionProperties properties = new ReceptionProperties();
        properties.setMaxConcurrentRunsPerTenant(1);
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        ReceptionTenantLimiter limiter = new ReceptionTenantLimiter(properties, new ReceptionMetrics(registry));

        AtomicReference<Runnable> submitted = new AtomicReference<>();
        Executor captureExecutor = submitted::set;
        CountDownLatch firstStarted = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        CountDownLatch secondDone = new CountDownLatch(1);
        limiter.submit("tenant-a", captureExecutor,
            () -> await(firstStarted, releaseFirst));
        Thread firstRunner = new Thread(() -> submitted.get().run());
        firstRunner.start();
        assertTrue(firstStarted.await(2, TimeUnit.SECONDS));

        limiter.submit("tenant-a", captureExecutor, secondDone::countDown);
        submitted.get().run();

        assertEquals(1D, counter(registry, "tenant_concurrency_deferred"));
        assertEquals(0D, counter(registry, "tenant_concurrency_dropped"));
        releaseFirst.countDown();
        assertTrue(secondDone.await(5, TimeUnit.SECONDS), "被限流的任务应延迟重投并最终执行");
        firstRunner.join(2000);
    }

    @Test
    void concurrencyLimitDropsExplicitlyWhenRetryBudgetIsExhausted() throws Exception {
        ReceptionProperties properties = new ReceptionProperties();
        properties.setMaxConcurrentRunsPerTenant(1);
        properties.setLimiterRetryMaxAttempts(1);
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        ReceptionTenantLimiter limiter = new ReceptionTenantLimiter(properties, new ReceptionMetrics(registry));

        AtomicReference<Runnable> submitted = new AtomicReference<>();
        Executor captureExecutor = submitted::set;
        CountDownLatch firstStarted = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        CountDownLatch secondDone = new CountDownLatch(1);
        limiter.submit("tenant-a", captureExecutor,
            () -> await(firstStarted, releaseFirst));
        Thread firstRunner = new Thread(() -> submitted.get().run());
        firstRunner.start();
        assertTrue(firstStarted.await(2, TimeUnit.SECONDS));

        limiter.submit("tenant-a", captureExecutor, secondDone::countDown);
        submitted.get().run();

        assertEquals(1D, counter(registry, "tenant_concurrency_dropped"));
        assertFalse(secondDone.await(300, TimeUnit.MILLISECONDS), "重试预算耗尽后不应再执行任务");
        releaseFirst.countDown();
        firstRunner.join(2000);
    }

    private static void await(CountDownLatch started, CountDownLatch release) {
        started.countDown();
        try {
            release.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private static double counter(SimpleMeterRegistry registry, String event) {
        Counter counter = registry.find("nail.reception.events")
            .tags("event", event, "tenant", "tenant-a").counter();
        return counter == null ? 0D : counter.count();
    }
}
