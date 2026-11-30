package org.ruoyi.nail.consumer.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.consumer.domain.ConsumerAccount;
import org.ruoyi.nail.consumer.domain.ConsumerIdentity;
import org.ruoyi.nail.consumer.domain.VerifiedIdentity;
import org.ruoyi.nail.consumer.mapper.ConsumerIdentityMapper;
import org.ruoyi.nail.consumer.security.ConsumerDataCipher;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/** Owns identity assignment; provider proof validation happens before entering this transaction. */
@RequiredArgsConstructor
public class ConsumerIdentityService {
    private final ConsumerIdentityMapper mapper;
    private final ConsumerDataCipher cipher;

    @Transactional(rollbackFor = Exception.class)
    public ConsumerAccount login(String tenantId, List<VerifiedIdentity> proofs, String requestId, String networkHash) {
        return assign(null, tenantId, proofs, requestId, networkHash);
    }

    @Transactional(rollbackFor = Exception.class)
    public ConsumerAccount bind(ConsumerPrincipal principal, List<VerifiedIdentity> proofs,
                                String requestId, String networkHash) {
        Objects.requireNonNull(principal);
        return assign(principal, principal.tenantId(), proofs, requestId, networkHash);
    }

    public ConsumerAccount requireActive(Long id) {
        ConsumerAccount account = mapper.findConsumer(id);
        if (account == null || !"ACTIVE".equals(account.getStatus())) {
            throw new NailBusinessException(NailErrorCode.CONSUMER_NOT_FOUND);
        }
        return account;
    }

    private ConsumerAccount assign(ConsumerPrincipal principal, String tenantId, List<VerifiedIdentity> proofs,
                                   String requestId, String networkHash) {
        Long requestedOwner = principal == null ? null : principal.consumerId();
        if (mapper.activeTenant(tenantId) != 1) throw new NailBusinessException(NailErrorCode.CONSUMER_SITE_INVALID);
        if (proofs == null || proofs.isEmpty() || proofs.size() > 2) {
            throw new NailBusinessException(NailErrorCode.CONSUMER_VERIFICATION_FAILED);
        }
        // Reserve and lock in deterministic order: overlapping OpenID/UnionID operations cannot race ownership.
        List<ConsumerIdentity> candidates = proofs.stream().distinct().map(this::identity)
            .sorted(Comparator.comparing(ConsumerIdentity::getExternalHash)).toList();
        List<ConsumerIdentity> locked = new ArrayList<>();
        for (ConsumerIdentity candidate : candidates) {
            mapper.reserve(candidate);
            locked.add(mapper.lockIdentity(candidate.getExternalHash()));
        }
        Long owner = requestedOwner;
        for (ConsumerIdentity identity : locked) {
            if (identity.getConsumerId() == null) continue;
            if (owner != null && !owner.equals(identity.getConsumerId())) {
                // Roll back all reservations. No implicit merge or order migration is permitted.
                throw new NailBusinessException(NailErrorCode.CONSUMER_IDENTITY_CONFLICT);
            }
            owner = identity.getConsumerId();
        }
        ConsumerAccount account;
        if (owner == null) {
            account = new ConsumerAccount();
            account.setId(IdWorker.getId());
            account.setDisplayName("新用户");
            account.setStatus("ACTIVE");
            mapper.insertConsumer(account);
        } else {
            account = mapper.lockConsumer(owner);
            if (account == null || !"ACTIVE".equals(account.getStatus())) {
                throw new NailBusinessException(NailErrorCode.CONSUMER_NOT_FOUND);
            }
        }
        if (principal != null) principal.requireAccount(account);
        for (ConsumerIdentity identity : locked) {
            if (identity.getConsumerId() == null && mapper.bind(identity.getId(), account.getId()) != 1) {
                throw new NailBusinessException(NailErrorCode.CONSUMER_IDENTITY_CONFLICT);
            }
        }
        mapper.joinTenant(account.getId(), tenantId);
        mapper.audit(IdWorker.getId(), account.getId(), tenantId, requestedOwner == null ? "LOGIN" : "BIND",
            proofs.get(0).type().name(), requestId, networkHash);
        mapper.recordActivity(account.getId());
        account.setVersion(account.getVersion() + 1);
        return account;
    }

    private ConsumerIdentity identity(VerifiedIdentity proof) {
        ConsumerIdentity identity = new ConsumerIdentity();
        identity.setId(IdWorker.getId());
        identity.setIdentityType(proof.type().name());
        identity.setAppId(proof.appId());
        identity.setExternalHash(cipher.fingerprint("identity", proof.type().name(), proof.appId(), proof.externalId()));
        identity.setExternalCipher(cipher.encrypt("identity:" + identity.getExternalHash(), proof.externalId()));
        return identity;
    }
}
