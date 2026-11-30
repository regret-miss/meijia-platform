package org.ruoyi.nail.reception.ai;

import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.concurrent.ExecutionException;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

@Component
public class ReceptionModelGuard {
    private final ReceptionProperties properties;
    private final ReceptionModelCircuitBreaker circuitBreaker;
    private final ExecutorService modelExecutor;

    public ReceptionModelGuard(
        ReceptionProperties properties,
        ReceptionModelCircuitBreaker circuitBreaker,
        @Qualifier("nailReceptionModelExecutor") ExecutorService modelExecutor) {
        this.properties = properties;
        this.circuitBreaker = circuitBreaker;
        this.modelExecutor = modelExecutor;
    }

    public <T> T execute(String tenantId, String modelName, Supplier<T> invocation) {
        return execute(tenantId, modelName, properties.getModelTimeout(), invocation);
    }

    public <T> T execute(String tenantId, String modelName, Duration timeout, Supplier<T> invocation) {
        ReceptionModelCircuitBreaker.Permit permit = circuitBreaker.acquire(tenantId, modelName);
        Future<T> future;
        try {
            future = modelExecutor.submit(invocation::get);
        } catch (RejectedExecutionException saturated) {
            circuitBreaker.failure(permit);
            throw new ReceptionModelUnavailableException(ReceptionModelFailureCode.EXECUTOR_SATURATED,
                "reception model executor is saturated", saturated);
        }
        try {
            T result = future.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
            circuitBreaker.success(permit);
            return result;
        } catch (TimeoutException deadlineExceeded) {
            future.cancel(true);
            circuitBreaker.failure(permit);
            throw new ReceptionModelUnavailableException(ReceptionModelFailureCode.TIMEOUT,
                "reception model call timed out", deadlineExceeded);
        } catch (InterruptedException interrupted) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            circuitBreaker.failure(permit);
            throw new ReceptionModelUnavailableException(ReceptionModelFailureCode.PROVIDER_ERROR,
                "reception model call was interrupted", interrupted);
        } catch (ExecutionException failure) {
            circuitBreaker.failure(permit);
            Throwable cause = failure.getCause() == null ? failure : failure.getCause();
            if (cause instanceof ReceptionModelUnavailableException known) {
                throw known;
            }
            throw new ReceptionModelUnavailableException(ReceptionModelFailureCode.PROVIDER_ERROR,
                "reception model call failed", cause);
        }
    }
}
