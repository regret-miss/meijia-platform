package org.ruoyi.nail.creation.lock;

import com.baomidou.lock.LockInfo;
import com.baomidou.lock.LockTemplate;
import com.baomidou.lock.executor.RedissonLockExecutor;
import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.function.Supplier;

@Component
@RequiredArgsConstructor
public class CreationResultLockExecutor {
    private static final long EXPIRE_MILLIS = 30_000L;
    private static final long ACQUIRE_MILLIS = 3_000L;

    private final LockTemplate lockTemplate;

    public <T> T execute(String lockKey, Supplier<T> action) {
        LockInfo lockInfo;
        try {
            lockInfo = lockTemplate.lock(lockKey, EXPIRE_MILLIS, ACQUIRE_MILLIS, RedissonLockExecutor.class);
        } catch (RuntimeException failure) {
            throw new NailBusinessException(NailErrorCode.CREATION_LOCK_UNAVAILABLE);
        }
        if (lockInfo == null) {
            throw new NailBusinessException(NailErrorCode.CREATION_RESULT_BUSY);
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

