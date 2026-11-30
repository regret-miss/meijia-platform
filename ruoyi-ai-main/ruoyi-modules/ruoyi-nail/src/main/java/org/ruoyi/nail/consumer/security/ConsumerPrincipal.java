package org.ruoyi.nail.consumer.security;

import org.ruoyi.nail.consumer.domain.ConsumerAccount;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;

public record ConsumerPrincipal(Long consumerId, String tenantId, String siteKey, long sessionEpoch) {
    public ConsumerPrincipal(Long consumerId, String tenantId, String siteKey) {
        this(consumerId, tenantId, siteKey, 0);
    }

    /** Recheck after acquiring the account row lock; the HTTP guard may have run before a revocation. */
    public void requireAccount(ConsumerAccount account) {
        if (account == null || !consumerId.equals(account.getId()) || !"ACTIVE".equals(account.getStatus())) {
            throw new NailBusinessException(NailErrorCode.CONSUMER_NOT_FOUND);
        }
        if (sessionEpoch < 0 || sessionEpoch != account.getSessionEpoch()) {
            throw new NailBusinessException(NailErrorCode.CONSUMER_VERIFICATION_FAILED);
        }
    }
}
