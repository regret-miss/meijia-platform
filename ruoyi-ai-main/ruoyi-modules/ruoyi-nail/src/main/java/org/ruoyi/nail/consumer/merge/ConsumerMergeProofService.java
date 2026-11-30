package org.ruoyi.nail.consumer.merge;

import org.ruoyi.nail.consumer.mapper.ConsumerMergeMapper;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import org.ruoyi.nail.consumer.domain.ConsumerIdentity;
import org.ruoyi.nail.consumer.domain.VerifiedIdentity;
import org.ruoyi.nail.consumer.mapper.ConsumerIdentityMapper;
import org.ruoyi.nail.consumer.security.ConsumerDataCipher;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.transaction.annotation.Transactional;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;

/** Receives only provider-verified proofs. Proof tickets cannot choose or create an identity owner. */
public class ConsumerMergeProofService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final ConsumerMergeMapper mapper;
    private final ConsumerIdentityMapper identities;
    private final ConsumerMergeCommands commands;
    private final ConsumerDataCipher cipher;
    private final Clock clock;

    public ConsumerMergeProofService(ConsumerMergeMapper mapper, ConsumerIdentityMapper identities,
        ConsumerMergeCommands commands, ConsumerDataCipher cipher, Clock clock) {
        this.mapper = mapper; this.identities = identities; this.commands = commands; this.cipher = cipher; this.clock = clock;
    }

    public record Ticket(String proofToken, boolean currentAccount, Instant expiresAt) {
        @Override public String toString() { return "MergeTicket[currentAccount=" + currentAccount + "]"; }
    }

    public Ticket replay(ConsumerPrincipal principal, String method, String requestId, String payloadHash) {
        Long id = commands.replay(command(principal, method, requestId, payloadHash));
        return id == null ? null : ticket(principal, id);
    }

    @Transactional(rollbackFor = Exception.class)
    public Ticket issue(ConsumerPrincipal principal, String method, List<VerifiedIdentity> proofs,
                        String requestId, String payloadHash, String networkHash) {
        if (method == null || !List.of("PHONE", "WECHAT").contains(method) || proofs == null || proofs.isEmpty() || proofs.size() > 2) invalid();
        if (proofs.stream().anyMatch(proof -> proof == null || ("PHONE".equals(method) != (proof.type() == VerifiedIdentity.Type.PHONE)))) invalid();
        Long id = commands.execute(command(principal, method, requestId, payloadHash), () -> {
            var requester = identities.lockConsumer(principal.consumerId());
            principal.requireAccount(requester);
            if (identities.hasMembership(principal.consumerId(), principal.tenantId()) != 1
                || identities.activeTenant(principal.tenantId()) != 1) invalid();
            LocalDateTime now = now();
            if (mapper.freshProofCount(principal.consumerId(), now) >= 10) {
                throw new NailBusinessException(NailErrorCode.CONSUMER_RATE_LIMITED);
            }
            List<ConsumerIdentity> verified = proofs.stream().distinct().map(proof -> {
                var identity = mapper.identity(cipher.fingerprint("identity", proof.type().name(), proof.appId(), proof.externalId()));
                if (identity == null || identity.getConsumerId() == null) invalid();
                return identity;
            }).toList();
            Long owner = verified.get(0).getConsumerId();
            if (verified.stream().anyMatch(identity -> !owner.equals(identity.getConsumerId()))) invalid();
            var account = identities.findConsumer(owner);
            if (account == null || !"ACTIVE".equals(account.getStatus())) invalid();
            byte[] random = new byte[32]; RANDOM.nextBytes(random);
            String token = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
            var row = new ConsumerMergeProof(); row.setId(IdWorker.getId()); row.setRequesterId(principal.consumerId());
            row.setVerifiedConsumerId(owner); row.setTenantId(principal.tenantId()); row.setSiteKey(principal.siteKey());
            row.setRequesterEpoch(principal.sessionEpoch()); row.setVerifiedEpoch(account.getSessionEpoch());
            row.setMethod(method); row.setProofHash(tokenHash(token)); row.setExpiresAt(now.plusMinutes(10));
            row.setTokenCipher(cipher.encrypt("merge-proof:" + row.getId(), token)); mapper.insertProof(row);
            for (var identity : verified) mapper.proofIdentity(row.getId(), identity.getId(), identity.getExternalHash());
            identities.auditOutcome(IdWorker.getId(), principal.consumerId(), principal.tenantId(), "MERGE_PROOF", method,
                requestId, networkHash, "SUCCESS");
            return row.getId();
        });
        return ticket(principal, id);
    }

    public String tokenHash(String token) {
        if (token == null || !token.matches("[A-Za-z0-9_-]{43}")) invalid();
        return cipher.fingerprint("merge-proof-token", token);
    }

    private Ticket ticket(ConsumerPrincipal principal, Long id) {
        var row = mapper.proof(id, principal.consumerId());
        if (row == null || !principal.tenantId().equals(row.getTenantId()) || !principal.siteKey().equals(row.getSiteKey())
            || row.getRequesterEpoch() != principal.sessionEpoch()
            || row.getConsumedBy() != null || row.getTokenCipher() == null || !row.getExpiresAt().isAfter(now())) invalid();
        principal.requireAccount(identities.findConsumer(principal.consumerId()));
        var verified = identities.findConsumer(row.getVerifiedConsumerId());
        if (verified == null || !"ACTIVE".equals(verified.getStatus()) || verified.getSessionEpoch() != row.getVerifiedEpoch()) invalid();
        return new Ticket(cipher.decrypt("merge-proof:" + row.getId(), row.getTokenCipher()),
            principal.consumerId().equals(row.getVerifiedConsumerId()), row.getExpiresAt().toInstant(ZoneOffset.UTC));
    }

    private ConsumerMergeCommands.Command command(ConsumerPrincipal principal, String method, String requestId, String payloadHash) {
        return new ConsumerMergeCommands.Command(ConsumerMergeCommands.Actor.CONSUMER, principal.consumerId(), principal.tenantId(),
            requestId, "ISSUE_PROOF", cipher.fingerprint("merge-proof-request", principal.siteKey(), method, payloadHash), null);
    }

    private LocalDateTime now() { return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC); }
    private static void invalid() { throw new NailBusinessException(NailErrorCode.CONSUMER_MERGE_INVALID); }
}
