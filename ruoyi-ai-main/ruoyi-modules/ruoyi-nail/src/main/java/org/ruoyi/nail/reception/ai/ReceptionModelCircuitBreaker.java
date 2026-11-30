package org.ruoyi.nail.reception.ai;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

@Component
@RequiredArgsConstructor
public class ReceptionModelCircuitBreaker {
    /** 摊销式空闲淘汰：每 256 次 acquire 检查一次健康状态的闲置时长。 */
    private static final int SWEEP_INTERVAL = 256;

    private final ReceptionProperties properties;
    private final Clock clock = Clock.systemUTC();
    private final ConcurrentHashMap<String, State> states = new ConcurrentHashMap<>();
    private final AtomicInteger accessSequence = new AtomicInteger();

    public Permit acquire(String tenantId, String modelName) {
        maybeSweep();
        String key = tenantId + ':' + modelName;
        State state = states.computeIfAbsent(key, ignored -> new State());
        synchronized (state) {
            state.touch();
            Instant now = clock.instant();
            if (state.openUntil != null && now.isBefore(state.openUntil)) {
                throw new ReceptionModelUnavailableException(ReceptionModelFailureCode.CIRCUIT_OPEN,
                    "reception model circuit is open");
            }
            if (state.openUntil != null) {
                if (state.probeInProgress) {
                    throw new ReceptionModelUnavailableException(ReceptionModelFailureCode.CIRCUIT_OPEN,
                        "reception model recovery probe is already running");
                }
                state.probeInProgress = true;
            }
            return new Permit(key, state);
        }
    }

    public void success(Permit permit) {
        synchronized (permit.state) {
            permit.state.touch();
            permit.state.failures = 0;
            permit.state.openUntil = null;
            permit.state.probeInProgress = false;
        }
    }

    public void failure(Permit permit) {
        synchronized (permit.state) {
            permit.state.touch();
            permit.state.probeInProgress = false;
            permit.state.failures++;
            if (permit.state.failures >= properties.getCircuitFailureThreshold()) {
                permit.state.openUntil = clock.instant().plus(properties.getCircuitOpenDuration());
            }
        }
    }

    public record Permit(String key, State state) {
    }

    public static final class State {
        private int failures;
        private Instant openUntil;
        private boolean probeInProgress;
        private final AtomicLong lastActiveNanos = new AtomicLong(System.nanoTime());

        void touch() {
            lastActiveNanos.set(System.nanoTime());
        }

        long lastActiveNanos() {
            return lastActiveNanos.get();
        }
    }

    /**
     * 移除健康（未熔断、无失败计数、无在飞探测）且超时未访问的状态。
     * 有失败计数的状态必须保留——否则会持续重置失败窗口，弱化熔断保护。
     */
    private void maybeSweep() {
        if ((accessSequence.incrementAndGet() & (SWEEP_INTERVAL - 1)) != 0) {
            return;
        }
        long cutoff = System.nanoTime() - properties.getCircuitStateIdleTtl().toNanos();
        states.entrySet().removeIf(entry -> {
            State state = entry.getValue();
            synchronized (state) {
                return state.openUntil == null && state.failures == 0 && !state.probeInProgress
                    && state.lastActiveNanos() < cutoff;
            }
        });
    }
}
