package org.ruoyi.nail.consumer.merge;

import org.ruoyi.nail.consumer.domain.ConsumerAccount;
import org.ruoyi.nail.consumer.domain.ConsumerIdentity;
import org.ruoyi.nail.consumer.mapper.ConsumerIdentityMapper;
import org.ruoyi.nail.consumer.mapper.ConsumerMergeAssessmentMapper;
import org.ruoyi.nail.consumer.mapper.ConsumerMergeMapper;
import org.ruoyi.nail.consumer.security.ConsumerDataCipher;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/** Recomputes current eligibility under row locks. A review never changes account ownership. */
public class ConsumerMergeAssessmentService {
    public enum Blocker {
        REQUEST_NOT_PENDING, VERIFICATION_EXPIRED, ACCOUNT_UNAVAILABLE, SESSION_GENERATION_CHANGED,
        VERIFIED_IDENTITY_CHANGED, PRIVACY_REQUEST_UNRESOLVED, ADDRESS_CAPACITY_EXCEEDED, BUSINESS_DATA_REVIEW_REQUIRED
    }
    public record Assessment(String requestId, int requestVersion, boolean eligible, String digest,
                             ConsumerMergeAssessmentMapper.Counts target, ConsumerMergeAssessmentMapper.Counts source,
                             List<Blocker> blockers, Instant verifiedUntil, List<String> domainBlockers) { }
    private final ConsumerMergeMapper requests;
    private final ConsumerIdentityMapper identities;
    private final ConsumerMergeAssessmentMapper facts;
    private final ConsumerDataCipher cipher;
    private final Clock clock;
    private final ConsumerMergeGuards guards;

    public ConsumerMergeAssessmentService(ConsumerMergeMapper requests, ConsumerIdentityMapper identities,
        ConsumerMergeAssessmentMapper facts, ConsumerDataCipher cipher, Clock clock, ConsumerMergeGuards guards) {
        this.requests = requests; this.identities = identities; this.facts = facts; this.cipher = cipher; this.clock = clock;
        this.guards = guards;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public Assessment assess(String tenant, Long id) {
        var snapshot = requests.request(id);
        inTenant(tenant, snapshot);
        // Identity assignment uses identity -> account locks. Use that same order, then lock the work order.
        var targetEvidence = requests.proofIdentities(snapshot.getTargetProofId());
        var sourceEvidence = requests.proofIdentities(snapshot.getSourceProofId());
        Map<String, ConsumerIdentity> verified = new LinkedHashMap<>();
        Stream.concat(targetEvidence.stream(), sourceEvidence.stream()).map(ConsumerMergeMapper.ProofIdentity::externalHash)
            .distinct().sorted().forEach(hash -> verified.put(hash, identities.lockIdentity(hash)));
        Map<Long, ConsumerAccount> accounts = new LinkedHashMap<>();
        Stream.of(snapshot.getTargetConsumerId(), snapshot.getSourceConsumerId()).sorted()
            .forEach(owner -> accounts.put(owner, identities.lockConsumer(owner)));
        var request = requests.lockRequest(id);
        inTenant(tenant, request);
        return evaluate(request, accounts, verified, targetEvidence, sourceEvidence);
    }

    /** Reuses the complete ownership scope held by the execution coordinator; never takes a late identity lock. */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public Assessment assessLocked(ConsumerMergeScopeLocks.Scope scope) {
        Map<String, ConsumerIdentity> verified = new LinkedHashMap<>();
        for (var identity : scope.identities()) verified.put(identity.getExternalHash(), identity);
        var request = scope.request();
        return evaluate(request, scope.accounts(), verified, requests.proofIdentities(request.getTargetProofId()),
            requests.proofIdentities(request.getSourceProofId()));
    }

    private Assessment evaluate(ConsumerMergeRequest request, Map<Long, ConsumerAccount> accounts,
        Map<String, ConsumerIdentity> verified, List<ConsumerMergeMapper.ProofIdentity> targetEvidence,
        List<ConsumerMergeMapper.ProofIdentity> sourceEvidence) {
        Long id = request.getId();
        var targetAccount = accounts.get(request.getTargetConsumerId());
        var sourceAccount = accounts.get(request.getSourceConsumerId());
        var blockers = new ArrayList<Blocker>();
        if (!"PENDING_REVIEW".equals(request.getStatus())) blockers.add(Blocker.REQUEST_NOT_PENDING);
        Instant until = request.getExpiresAt().toInstant(ZoneOffset.UTC);
        if (!until.isAfter(clock.instant())) blockers.add(Blocker.VERIFICATION_EXPIRED);
        if (!active(targetAccount) || !active(sourceAccount)) blockers.add(Blocker.ACCOUNT_UNAVAILABLE);
        if (targetAccount != null && targetAccount.getSessionEpoch() != request.getTargetEpoch()
            || sourceAccount != null && sourceAccount.getSessionEpoch() != request.getSourceEpoch()) {
            blockers.add(Blocker.SESSION_GENERATION_CHANGED);
        }
        if (!matches(targetEvidence, request.getTargetConsumerId(), verified)
            || !matches(sourceEvidence, request.getSourceConsumerId(), verified)) blockers.add(Blocker.VERIFIED_IDENTITY_CHANGED);
        // READ_COMMITTED avoids an earlier nonlocking lookup hiding a just-committed privacy or address write.
        var target = facts.counts(request.getTargetConsumerId());
        var source = facts.counts(request.getSourceConsumerId());
        if (facts.unresolvedPrivacy(request.getTargetConsumerId()) != null || facts.unresolvedPrivacy(request.getSourceConsumerId()) != null) {
            blockers.add(Blocker.PRIVACY_REQUEST_UNRESOLVED);
        }
        if (target.addresses() + source.addresses() > 20) blockers.add(Blocker.ADDRESS_CAPACITY_EXCEEDED);
        var domainBlockers = guards.blockers(request.getTargetConsumerId(), request.getSourceConsumerId());
        if (!domainBlockers.isEmpty()) blockers.add(Blocker.BUSINESS_DATA_REVIEW_REQUIRED);
        String digest = cipher.fingerprint("merge-assessment-v1", id.toString(), request.getTenantId(), request.getVersion().toString(),
            accountRevision(targetAccount), accountRevision(sourceAccount), target.toString(), source.toString(), blockers.toString(), until.toString(), domainBlockers.toString());
        return new Assessment(id.toString(), request.getVersion(), blockers.isEmpty(), digest, target, source, List.copyOf(blockers), until, domainBlockers);
    }

    private static boolean matches(List<ConsumerMergeMapper.ProofIdentity> evidence, Long owner, Map<String, ConsumerIdentity> current) {
        return !evidence.isEmpty() && evidence.stream().allMatch(proof -> {
            var identity = current.get(proof.externalHash());
            return identity != null && proof.identityId().equals(identity.getId()) && owner.equals(identity.getConsumerId());
        });
    }
    private static String accountRevision(ConsumerAccount account) {
        return account == null ? "missing" : account.getId() + ":" + account.getStatus() + ":" + account.getVersion() + ":" + account.getSessionEpoch();
    }
    private static boolean active(ConsumerAccount account) { return account != null && "ACTIVE".equals(account.getStatus()); }
    private static void inTenant(String tenant, ConsumerMergeRequest row) {
        if (tenant == null || row == null || !tenant.equals(row.getTenantId())) throw new NailBusinessException(NailErrorCode.CONSUMER_MERGE_NOT_FOUND);
    }
}
