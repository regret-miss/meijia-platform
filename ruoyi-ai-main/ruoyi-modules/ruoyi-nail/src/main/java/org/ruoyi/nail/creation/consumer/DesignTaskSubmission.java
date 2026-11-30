package org.ruoyi.nail.creation.consumer;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.nail.creation.service.CreationTaskDispatcher;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** The persisted QUEUED task is the recovery record. No provider work can escape a rolled-back transaction. */
@Slf4j
@RequiredArgsConstructor
public class DesignTaskSubmission {
    private final CreationTaskDispatcher dispatcher;

    public void afterCommit(String tenant, Long taskId) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Design submission requires a transaction");
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() {
                try { dispatcher.dispatch(tenant, taskId); }
                catch (RuntimeException e) {
                    log.warn("Design task remains queued for recovery, tenant={}, taskId={}", tenant, taskId);
                }
            }
        });
    }
}
