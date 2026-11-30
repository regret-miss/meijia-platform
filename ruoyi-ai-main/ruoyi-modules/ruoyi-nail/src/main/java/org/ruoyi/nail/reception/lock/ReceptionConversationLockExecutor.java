package org.ruoyi.nail.reception.lock;

import com.baomidou.lock.LockInfo;
import com.baomidou.lock.LockTemplate;
import com.baomidou.lock.executor.RedissonLockExecutor;
import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.function.Supplier;

@Component
@RequiredArgsConstructor
public class ReceptionConversationLockExecutor {
    private final LockTemplate lockTemplate;
    private final ReceptionProperties properties;

    public <T> T execute(String lockKey, Supplier<T> action) {
        LockInfo lockInfo;
        try {
            long expireMillis = properties.getProcessingTimeout().plusSeconds(30).toMillis();
            lockInfo = lockTemplate.lock(lockKey, expireMillis, properties.getLockAcquireTimeout().toMillis(),
                RedissonLockExecutor.class);
        } catch (RuntimeException failure) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_LOCK_UNAVAILABLE);
        }
        if (lockInfo == null) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_BUSY);
        }
        boolean releaseAfterTransaction = registerTransactionRelease(lockInfo);
        try {
            return action.get();
        } finally {
            if (!releaseAfterTransaction) {
                lockTemplate.releaseLock(lockInfo);
            }
        }
    }

    private boolean registerTransactionRelease(LockInfo lockInfo) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return false;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                lockTemplate.releaseLock(lockInfo);
            }
        });
        return true;
    }
}
