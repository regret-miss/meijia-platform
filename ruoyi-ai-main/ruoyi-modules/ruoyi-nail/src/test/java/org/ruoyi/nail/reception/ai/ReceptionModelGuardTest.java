package org.ruoyi.nail.reception.ai;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;
import org.ruoyi.nail.reception.config.ReceptionProperties;

import java.time.Duration;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Tag("dev")
class ReceptionModelGuardTest {
    private final ThreadPoolExecutor executor = new ThreadPoolExecutor(4, 4, 0L, TimeUnit.MILLISECONDS,
        new LinkedBlockingQueue<>());

    @AfterEach
    void shutdown() {
        executor.shutdownNow();
    }

    @Test
    void hardTimeoutOpensCircuitAfterConfiguredFailures() {
        ReceptionProperties properties = new ReceptionProperties();
        properties.setModelTimeout(Duration.ofMillis(20));
        properties.setCircuitFailureThreshold(3);
        ReceptionModelGuard guard = new ReceptionModelGuard(properties,
            new ReceptionModelCircuitBreaker(properties), executor);

        for (int index = 0; index < 3; index++) {
            ReceptionModelUnavailableException failure = assertThrows(ReceptionModelUnavailableException.class,
                () -> guard.execute("tenant-a", "model-a", () -> sleep(Duration.ofSeconds(5))));
            assertEquals(ReceptionModelFailureCode.TIMEOUT, failure.getFailureCode());
        }
        ReceptionModelUnavailableException open = assertThrows(ReceptionModelUnavailableException.class,
            () -> guard.execute("tenant-a", "model-a", () -> "should-not-run"));
        assertEquals(ReceptionModelFailureCode.CIRCUIT_OPEN, open.getFailureCode());
    }

    @Test
    void perInvocationTimeoutOverridesLongerGlobalTimeout() {
        ReceptionProperties properties = new ReceptionProperties();
        properties.setModelTimeout(Duration.ofSeconds(20));
        ReceptionModelGuard guard = new ReceptionModelGuard(properties,
            new ReceptionModelCircuitBreaker(properties), executor);

        ReceptionModelUnavailableException failure = assertThrows(ReceptionModelUnavailableException.class,
            () -> guard.execute("tenant-a", "model-a", Duration.ofMillis(20),
                () -> sleep(Duration.ofSeconds(5))));

        assertEquals(ReceptionModelFailureCode.TIMEOUT, failure.getFailureCode());
    }

    private static String sleep(Duration duration) {
        try {
            Thread.sleep(duration.toMillis());
            return "late";
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new ReceptionModelUnavailableException("interrupted", interrupted);
        }
    }
}
