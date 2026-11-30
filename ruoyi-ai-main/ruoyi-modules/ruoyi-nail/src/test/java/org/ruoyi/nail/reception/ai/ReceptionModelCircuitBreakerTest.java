package org.ruoyi.nail.reception.ai;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.ai.ReceptionModelCircuitBreaker.Permit;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Tag("dev")
class ReceptionModelCircuitBreakerTest {

    @Test
    void recoveryProbeRunsAloneAndSuccessClosesCircuit() throws InterruptedException {
        ReceptionModelCircuitBreaker breaker = breaker(2, Duration.ofMillis(40));
        Permit first = breaker.acquire("tenant-a", "model-a");
        breaker.failure(first);
        Permit second = breaker.acquire("tenant-a", "model-a");
        breaker.failure(second);
        assertCircuitOpen(breaker);

        Thread.sleep(80);

        Permit probe = breaker.acquire("tenant-a", "model-a");
        ReceptionModelUnavailableException concurrent = assertThrows(ReceptionModelUnavailableException.class,
            () -> breaker.acquire("tenant-a", "model-a"));
        assertEquals(ReceptionModelFailureCode.CIRCUIT_OPEN, concurrent.getFailureCode());

        breaker.success(probe);
        assertDoesNotThrow(() -> breaker.success(breaker.acquire("tenant-a", "model-a")));
    }

    @Test
    void failedRecoveryProbeReopensCircuitImmediately() throws InterruptedException {
        ReceptionModelCircuitBreaker breaker = breaker(1, Duration.ofMillis(40));
        Permit first = breaker.acquire("tenant-a", "model-a");
        breaker.failure(first);
        assertCircuitOpen(breaker);

        Thread.sleep(80);

        Permit probe = breaker.acquire("tenant-a", "model-a");
        breaker.failure(probe);
        assertCircuitOpen(breaker);
    }

    @Test
    void failuresBelowThresholdNeverOpenTheCircuit() {
        ReceptionModelCircuitBreaker breaker = breaker(3, Duration.ofMillis(40));
        Permit first = breaker.acquire("tenant-a", "model-a");
        breaker.failure(first);
        Permit second = breaker.acquire("tenant-a", "model-a");
        breaker.failure(second);
        assertDoesNotThrow(() -> breaker.success(breaker.acquire("tenant-a", "model-a")));
    }

    private ReceptionModelCircuitBreaker breaker(int failureThreshold, Duration openDuration) {
        ReceptionProperties properties = new ReceptionProperties();
        properties.setCircuitFailureThreshold(failureThreshold);
        properties.setCircuitOpenDuration(openDuration);
        return new ReceptionModelCircuitBreaker(properties);
    }

    private static void assertCircuitOpen(ReceptionModelCircuitBreaker breaker) {
        ReceptionModelUnavailableException open = assertThrows(ReceptionModelUnavailableException.class,
            () -> breaker.acquire("tenant-a", "model-a"));
        assertEquals(ReceptionModelFailureCode.CIRCUIT_OPEN, open.getFailureCode());
    }
}
