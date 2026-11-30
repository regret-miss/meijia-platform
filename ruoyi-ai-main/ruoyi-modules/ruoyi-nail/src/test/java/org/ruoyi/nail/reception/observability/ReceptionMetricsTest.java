package org.ruoyi.nail.reception.observability;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.nail.reception.config.ReceptionModuleConfiguration;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@Tag("dev")
class ReceptionMetricsTest {

    @Test
    void exposesTenantEventsDurationsAndQueuePressure() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        ReceptionMetrics metrics = new ReceptionMetrics(registry);
        AtomicInteger queued = new AtomicInteger(3);
        AtomicInteger active = new AtomicInteger(2);
        ArrayBlockingQueue<Runnable> executorQueue = new ArrayBlockingQueue<>(5);
        executorQueue.add(() -> { });

        metrics.event("webhook.accepted", "tenant-a");
        metrics.event("webhook.accepted", "tenant-a", 2D);
        metrics.event("webhook.accepted", "tenant-a", 0D);
        metrics.duration("end-to-end", "tenant-a", 1_000_000L);
        metrics.bindTenantState("tenant-a", queued, active);
        metrics.bindExecutorQueue("reception", executorQueue);

        assertEquals(3D, registry.get("nail.reception.events")
            .tags("event", "webhook.accepted", "tenant", "tenant-a").counter().count());
        assertEquals(1L, registry.get("nail.reception.duration")
            .tags("phase", "end-to-end", "tenant", "tenant-a").timer().count());
        assertEquals(3D, gauge(registry, "nail.reception.tenant.queue.depth", "tenant", "tenant-a"));
        assertEquals(2D, gauge(registry, "nail.reception.tenant.active", "tenant", "tenant-a"));
        assertEquals(1D, gauge(registry, "nail.reception.executor.queue.depth", "executor", "reception"));
        assertEquals(4D, gauge(registry, "nail.reception.executor.queue.remaining", "executor", "reception"));

        queued.set(4);
        executorQueue.add(() -> { });
        assertEquals(4D, gauge(registry, "nail.reception.tenant.queue.depth", "tenant", "tenant-a"));
        assertEquals(2D, gauge(registry, "nail.reception.executor.queue.depth", "executor", "reception"));
    }

    @Test
    void bindsGaugesAfterSpringHasInitializedTaskExecutorQueues() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        ReceptionMetrics metrics = new ReceptionMetrics(registry);
        ReceptionProperties properties = new ReceptionProperties();
        ReceptionModuleConfiguration configuration = new ReceptionModuleConfiguration();
        ThreadPoolTaskExecutor messageExecutor = configuration.nailReceptionExecutor(properties);
        ThreadPoolTaskExecutor knowledgeExecutor = configuration.nailKnowledgeIndexExecutor(properties);

        messageExecutor.initialize();
        knowledgeExecutor.initialize();
        try {
            configuration.nailReceptionQueueMetrics(messageExecutor, knowledgeExecutor, metrics)
                .afterSingletonsInstantiated();

            assertEquals(0D, gauge(registry, "nail.reception.executor.queue.depth", "executor", "message"));
            assertEquals(0D, gauge(registry, "nail.reception.executor.queue.depth", "executor", "knowledge"));
        } finally {
            messageExecutor.shutdown();
            knowledgeExecutor.shutdown();
        }
    }

    private static double gauge(SimpleMeterRegistry registry, String name, String tag, String value) {
        var gauge = registry.find(name).tag(tag, value).gauge();
        assertNotNull(gauge);
        return gauge.value();
    }
}
