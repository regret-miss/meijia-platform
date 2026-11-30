package org.ruoyi.nail.consumer.merge;

import org.ruoyi.nail.consumer.mapper.ConsumerMergeMapper;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import org.ruoyi.nail.consumer.mapper.ConsumerIdentityMapper;
import org.ruoyi.nail.consumer.security.ConsumerDataCipher;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/** Two fresh proofs authorize a review request, never an implicit transfer of orders or private data. */
public class ConsumerMergeRequestService {
    public enum State { PENDING_REVIEW, CANCELLED, REJECTED, EXPIRED, EXECUTED, ROLLED_BACK }
    public enum Rejection { IDENTITY_UNCLEAR, DUPLICATE_NOT_CONFIRMED, USER_WITHDREW }
    public record RequestView(String id, String status, int version, boolean keepsCurrentAccount,
                              String reason, Instant expiresAt, Instant createdAt) { }
    public record ReviewView(String id, String targetConsumerId, String sourceConsumerId, String status,
                             int version, String reason, Instant expiresAt, Instant createdAt) { }
    private final ConsumerMergeMapper mapper;
    private final ConsumerIdentityMapper identities;
    private final ConsumerMergeCommands commands;
    private final ConsumerMergeProofService proofs;
    private final ConsumerDataCipher cipher;
    private final Clock clock;

    public ConsumerMergeRequestService(ConsumerMergeMapper mapper, ConsumerIdentityMapper identities, ConsumerMergeCommands commands,
        ConsumerMergeProofService proofs, ConsumerDataCipher cipher, Clock clock) {
        this.mapper = mapper; this.identities = identities; this.commands = commands; this.proofs = proofs; this.cipher = cipher; this.clock = clock;
    }

    @Transactional(rollbackFor = Exception.class)
    public RequestView open(ConsumerPrincipal principal, String targetToken, String sourceToken, String requestId) {
        String targetHash = proofs.tokenHash(targetToken), sourceHash = proofs.tokenHash(sourceToken);
        if (targetHash.equals(sourceHash)) invalid();
        var command = command(ConsumerMergeCommands.Actor.CONSUMER, principal.consumerId(), principal.tenantId(), requestId,
            "OPEN_REQUEST", cipher.fingerprint("merge-open", principal.siteKey(), targetHash, sourceHash), null);
        Long id = commands.execute(command, () -> {
            // Lock tickets and identities in a consistent order, before account locks used by normal login/bind.
            var tickets = Stream.of(targetHash, sourceHash).sorted().map(mapper::lockProof).toList();
            for (var ticket : tickets) validateTicket(principal, ticket);
            var target = tickets.stream().filter(ticket -> targetHash.equals(ticket.getProofHash())).findFirst().orElseThrow();
            var source = tickets.stream().filter(ticket -> sourceHash.equals(ticket.getProofHash())).findFirst().orElseThrow();
            if (!principal.consumerId().equals(target.getVerifiedConsumerId())
                || principal.consumerId().equals(source.getVerifiedConsumerId())) invalid();
            record VerifiedBinding(Long identityId, String hash, Long owner) { }
            java.util.ArrayList<VerifiedBinding> bindings = new java.util.ArrayList<>();
            for (var ticket : tickets) {
                var evidence = mapper.proofIdentities(ticket.getId());
                if (evidence.isEmpty() || evidence.size() > 2) invalid();
                for (var item : evidence) {
                    bindings.add(new VerifiedBinding(item.identityId(), item.externalHash(), ticket.getVerifiedConsumerId()));
                }
            }
            bindings.sort(Comparator.comparing(b -> b.hash()));
            for (var binding : bindings) {
                var current = identities.lockIdentity(binding.hash());
                if (current == null || !binding.identityId().equals(current.getId()) || !binding.owner().equals(current.getConsumerId())) invalid();
            }
            for (Long owner : Stream.of(target.getVerifiedConsumerId(), source.getVerifiedConsumerId()).sorted().toList()) {
                var account = identities.lockConsumer(owner);
                if (account == null || !"ACTIVE".equals(account.getStatus())) invalid();
                long provenEpoch = owner.equals(target.getVerifiedConsumerId()) ? target.getVerifiedEpoch() : source.getVerifiedEpoch();
                if (account.getSessionEpoch() != provenEpoch) invalid();
                if (owner.equals(principal.consumerId())) principal.requireAccount(account);
            }
            if (identities.activeTenant(principal.tenantId()) != 1 || identities.hasMembership(principal.consumerId(), principal.tenantId()) != 1) invalid();
            if (mapper.pendingForPair(target.getVerifiedConsumerId(), source.getVerifiedConsumerId(), now()) != null) {
                throw new NailBusinessException(NailErrorCode.CONSUMER_MERGE_PENDING);
            }
            var request = new ConsumerMergeRequest(); request.setId(IdWorker.getId()); request.setTenantId(principal.tenantId());
            request.setSiteKey(principal.siteKey()); request.setTargetConsumerId(target.getVerifiedConsumerId());
            request.setSourceConsumerId(source.getVerifiedConsumerId()); request.setTargetProofId(target.getId());
            request.setTargetEpoch(target.getVerifiedEpoch()); request.setSourceEpoch(source.getVerifiedEpoch());
            request.setSourceProofId(source.getId()); request.setExpiresAt(now().plusHours(24)); mapper.insertRequest(request);
            for (var ticket : tickets) if (mapper.consume(ticket.getId(), request.getId()) != 1) invalid();
            return request.getId();
        });
        return get(principal, id);
    }

    public RequestView get(ConsumerPrincipal principal, Long id) {
        var row = mapper.request(id); owned(principal, row); return view(principal, row);
    }

    public List<RequestView> list(ConsumerPrincipal principal, Long beforeId) {
        return mapper.ownedRequests(principal.tenantId(), principal.consumerId(), before(beforeId)).stream().map(row -> view(principal, row)).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public RequestView cancel(ConsumerPrincipal principal, Long id, int version, String requestId) {
        commands.execute(command(ConsumerMergeCommands.Actor.CONSUMER, principal.consumerId(), principal.tenantId(), requestId, "CANCEL",
            cipher.fingerprint("merge-cancel", principal.siteKey(), id.toString(), Integer.toString(version)), "USER_WITHDREW"), () -> {
            principal.requireAccount(identities.lockConsumer(principal.consumerId()));
            var row = mapper.lockRequest(id); owned(principal, row); pending(row, version);
            transition(row, "CANCELLED", "USER_WITHDREW", null); return id;
        });
        return get(principal, id);
    }

    public List<ReviewView> queue(String tenant, State state, Long beforeId) {
        tenant(tenant); if (state == null) invalid();
        return mapper.reviewQueue(tenant, state.name(), before(beforeId)).stream().map(this::review).toList();
    }

    public ReviewView review(String tenant, Long id) {
        tenant(tenant); var row = mapper.request(id); inTenant(tenant, row); return review(row);
    }

    @Transactional(rollbackFor = Exception.class)
    public ReviewView reject(String tenant, Long actor, Long id, int version, Rejection reason, String requestId) {
        if (reason == null) invalid();
        commands.execute(command(ConsumerMergeCommands.Actor.STAFF, actor, tenant, requestId, "REJECT",
            cipher.fingerprint("merge-reject", id.toString(), Integer.toString(version), reason.name()), reason.name()), () -> {
            var row = mapper.lockRequest(id); inTenant(tenant, row); pending(row, version);
            transition(row, "REJECTED", reason.name(), actor); return id;
        });
        return review(tenant, id);
    }

    @Transactional(rollbackFor = Exception.class)
    public void expireRequest(Long id) {
        var snapshot = mapper.request(id);
        if (snapshot == null || !"PENDING_REVIEW".equals(snapshot.getStatus()) || snapshot.getExpiresAt().isAfter(now())) return;
        commands.execute(command(ConsumerMergeCommands.Actor.WORKER, id, snapshot.getTenantId(), "merge-expire-" + id, "EXPIRE",
            cipher.fingerprint("merge-expire", id.toString()), "VERIFICATION_EXPIRED"), () -> {
            var row = mapper.lockRequest(id);
            if ("PENDING_REVIEW".equals(row.getStatus()) && !row.getExpiresAt().isAfter(now())) transition(row, "EXPIRED", "VERIFICATION_EXPIRED", null);
            return id;
        });
    }

    private void validateTicket(ConsumerPrincipal principal, ConsumerMergeProof proof) {
        if (proof == null || !principal.consumerId().equals(proof.getRequesterId()) || !principal.tenantId().equals(proof.getTenantId())
            || !principal.siteKey().equals(proof.getSiteKey()) || proof.getRequesterEpoch() != principal.sessionEpoch()
            || proof.getConsumedBy() != null || !proof.getExpiresAt().isAfter(now())) invalid();
    }

    private void pending(ConsumerMergeRequest row, int version) {
        if (!"PENDING_REVIEW".equals(row.getStatus()) || row.getVersion() != version || !row.getExpiresAt().isAfter(now())) {
            throw new NailBusinessException(NailErrorCode.CONSUMER_MERGE_STATE_INVALID);
        }
    }

    private void transition(ConsumerMergeRequest row, String state, String reason, Long actor) {
        if (mapper.transition(row.getId(), row.getVersion(), state, reason, actor) != 1) throw new NailBusinessException(NailErrorCode.CONSUMER_MERGE_STATE_INVALID);
    }

    private RequestView view(ConsumerPrincipal principal, ConsumerMergeRequest row) {
        return new RequestView(row.getId().toString(), row.getStatus(), row.getVersion(), principal.consumerId().equals(row.getTargetConsumerId()),
            row.getReviewReason(), instant(row.getExpiresAt()), instant(row.getCreateTime()));
    }

    private ReviewView review(ConsumerMergeRequest row) {
        return new ReviewView(row.getId().toString(), row.getTargetConsumerId().toString(), row.getSourceConsumerId().toString(),
            row.getStatus(), row.getVersion(), row.getReviewReason(), instant(row.getExpiresAt()), instant(row.getCreateTime()));
    }

    private void owned(ConsumerPrincipal principal, ConsumerMergeRequest row) {
        inTenant(principal.tenantId(), row);
        if (!principal.consumerId().equals(row.getTargetConsumerId()) && !principal.consumerId().equals(row.getSourceConsumerId())) notFound();
    }

    private ConsumerMergeCommands.Command command(ConsumerMergeCommands.Actor type, Long actor, String tenant, String request,
        String operation, String hash, String reason) { return new ConsumerMergeCommands.Command(type, actor, tenant, request, operation, hash, reason); }
    private static void inTenant(String tenant, ConsumerMergeRequest row) { if (row == null || !tenant.equals(row.getTenantId())) notFound(); }
    private static void tenant(String tenant) { if (tenant == null || !tenant.matches("[A-Za-z0-9_-]{1,20}")) invalid(); }
    private static Long before(Long value) { if (value != null && value <= 0) invalid(); return value == null ? Long.MAX_VALUE : value; }
    private LocalDateTime now() { return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC); }
    private static Instant instant(LocalDateTime value) { return value.toInstant(ZoneOffset.UTC); }
    private static void invalid() { throw new NailBusinessException(NailErrorCode.CONSUMER_MERGE_INVALID); }
    private static void notFound() { throw new NailBusinessException(NailErrorCode.CONSUMER_MERGE_NOT_FOUND); }
}
