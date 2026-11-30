package org.ruoyi.nail.consumer.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.consumer.domain.AgreementType;
import org.ruoyi.nail.consumer.domain.ConsumerConsent;
import org.ruoyi.nail.consumer.mapper.ConsumerConsentMapper;
import org.ruoyi.nail.consumer.mapper.ConsumerIdentityMapper;
import org.ruoyi.nail.consumer.security.ConsumerDataCipher;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.request.NailRequestIds;
import org.springframework.transaction.annotation.Transactional;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

@RequiredArgsConstructor
public class ConsumerConsentService {
    private final ConsumerConsentMapper mapper;
    private final ConsumerIdentityMapper identities;
    private final ConsumerDataCipher cipher;

    @Transactional(rollbackFor = Exception.class)
    public Receipt accept(ConsumerPrincipal principal, AgreementType type, Long agreementId, String requestId,
                          Evidence evidence) {
        return record(principal, type, Objects.requireNonNull(agreementId), "ACCEPT", requestId, evidence);
    }

    @Transactional(rollbackFor = Exception.class)
    public Receipt withdraw(ConsumerPrincipal principal, AgreementType type, String requestId, Evidence evidence) {
        return record(principal, type, null, "WITHDRAW", requestId, evidence);
    }

    public List<ConsentState> states(Long consumerId) {
        return Arrays.stream(AgreementType.values()).map(type -> state(consumerId, type)).toList();
    }

    public void requirePhotoConsent(Long consumerId) {
        if (!state(consumerId, AgreementType.HAND_PHOTO).accepted()) {
            throw new NailBusinessException(NailErrorCode.CONSUMER_CONSENT_REQUIRED);
        }
    }

    private ConsentState state(Long consumerId, AgreementType type) {
        var current = mapper.current(type);
        var latest = mapper.latest(consumerId, type);
        boolean accepted = current != null && latest != null && "ACCEPT".equals(latest.getDecision())
            && current.getId().equals(latest.getAgreementId());
        return new ConsentState(type, current == null ? null : current.getId().toString(), accepted);
    }

    private Receipt record(ConsumerPrincipal principal, AgreementType type, Long agreementId, String decision,
                           String requestId, Evidence evidence) {
        NailRequestIds.requireValid(requestId);
        Objects.requireNonNull(type);
        var account = identities.lockConsumer(principal.consumerId());
        principal.requireAccount(account);
        String hash = cipher.fingerprint("consent", type.name(), String.valueOf(agreementId), decision,
            principal.tenantId(), principal.siteKey());
        var previous = mapper.byRequest(principal.consumerId(), requestId);
        if (previous != null) {
            if (!hash.equals(previous.getRequestHash())) throw new NailBusinessException(NailErrorCode.REQUEST_ID_CONFLICT);
            return receipt(previous);
        }
        if ("ACCEPT".equals(decision)) {
            var current = mapper.current(type);
            if (current == null || !current.getId().equals(agreementId)) {
                throw new NailBusinessException(NailErrorCode.CONSUMER_AGREEMENT_STALE);
            }
        }
        ConsumerConsent consent = new ConsumerConsent();
        consent.setId(IdWorker.getId());
        consent.setConsumerId(principal.consumerId());
        consent.setTenantId(principal.tenantId());
        consent.setAgreementType(type);
        consent.setAgreementId(agreementId);
        consent.setDecision(decision);
        consent.setRequestId(requestId);
        consent.setRequestHash(hash);
        consent.setChannel(principal.siteKey());
        consent.setNetworkCipher(cipher.encrypt("consent:" + consent.getId(), evidence.networkAddress()));
        consent.setUserAgent(evidence.userAgent() == null ? "" : evidence.userAgent().substring(0, Math.min(512, evidence.userAgent().length())));
        mapper.append(consent);
        identities.recordActivity(principal.consumerId());
        return receipt(consent);
    }

    private static Receipt receipt(ConsumerConsent consent) {
        return new Receipt(consent.getId().toString(), consent.getAgreementType(), consent.getDecision());
    }

    public record Evidence(String networkAddress, String userAgent) {
        @Override public String toString() { return "ConsentEvidence[redacted]"; }
    }
    public record Receipt(String id, AgreementType type, String decision) { }
    public record ConsentState(AgreementType type, String currentAgreementId, boolean accepted) { }
}
