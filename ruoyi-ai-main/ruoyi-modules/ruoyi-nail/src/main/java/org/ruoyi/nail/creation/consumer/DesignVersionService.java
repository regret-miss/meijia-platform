package org.ruoyi.nail.creation.consumer;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.service.ConsumerMutationService;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.request.NailRequestIds;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import static org.ruoyi.nail.creation.consumer.ConsumerDesignTypes.*;

/** One session lock serializes candidate creation, both independent reviews and owner confirmation. */
@RequiredArgsConstructor
public class DesignVersionService {
    private final ConsumerDesignMapper mapper;
    private final DesignSupport support;
    private final DesignBriefService briefs;
    private final ConsumerMutationService mutations;
    private final DesignQueries queries;
    private final DesignAttemptMapper attempts;
    private final DesignSnapshots snapshots;

    public record ReviewQueueItem(String sessionId, List<Candidate> candidates) { }
    @Transactional(rollbackFor=Exception.class)
    public List<ReviewQueueItem> queue(String tenant, Long after) {
        DesignSupport.tenant(tenant);
        if (after == null || after < 0) DesignSupport.invalid();
        return mapper.reviewQueue(tenant, after).stream().map(id -> {
            var session = mapper.lock(tenant, id);
            return new ReviewQueueItem(id.toString(), mapper.lockResults(tenant, id).stream()
                .filter(r -> r.getTaskId().equals(session.getTaskId()))
                .map(r -> queries.candidate(r, true, session.getConfirmedVersionId() == null)).toList());
        }).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public Candidate review(String tenant, Long actor, Long id, ReviewKind kind, Review input, String requestId) {
        DesignSupport.tenant(tenant);
        if (actor == null || actor <= 0 || kind == null) DesignSupport.invalid();
        support.validate(input);
        NailRequestIds.requireValid(requestId);
        String hash = support.hash(List.of(id, kind, input));
        var session = lockForResult(tenant, id);
        var receipt = mapper.receipt(tenant, actor, requestId);
        if (receipt != null) {
            if (!receipt.getVersionId().equals(id) || !receipt.getRequestHash().equals(hash)) {
                throw new NailBusinessException(NailErrorCode.REQUEST_ID_CONFLICT);
            }
            var previous = result(tenant, session.getId(), id);
            return queries.candidate(previous, true, session.getConfirmedVersionId() == null && previous.getTaskId().equals(session.getTaskId()));
        }
        if (session.getConfirmedVersionId() != null || "CANCELLED".equals(session.getStatus())) DesignSupport.conflict();
        var result = result(tenant, session.getId(), id);
        if (!result.getTaskId().equals(session.getTaskId())) DesignSupport.conflict();
        var attempt = attempts.lock(tenant, result.getTaskId());
        var version = mapper.version(tenant, id);
        String snapshot = snapshots.capture(attempt, result);
        if (version == null) {
            if (input.version() != 0) DesignSupport.conflict();
            mapper.insertVersion(tenant, id, session.getId(), session.getTaskId(), snapshot, DesignSupport.digest(snapshot));
        } else {
            snapshots.verify(version, snapshot);
        }
        if (input.decision() == Decision.APPROVE) {
            briefs.requireCulture(tenant, attempt.getSiteKey(), attempt.getCultureElementVersionId());
        }
        if (mapper.review(tenant, id, input.version(), kind.name(), input.decision().name()) != 1) DesignSupport.conflict();
        mapper.recordReview(IdWorker.getId(), tenant, id, actor, requestId, hash, kind.name(), input.decision().name(), input.reason());
        return queries.candidate(result(tenant, session.getId(), id), true, true);
    }

    @Transactional(rollbackFor = Exception.class)
    public SessionView confirm(ConsumerPrincipal owner, Long id, Command input, String requestId) {
        support.owner(owner);
        support.validate(input);
        String hash = support.hash(List.of(owner.tenantId(), owner.siteKey(), id, input));
        var receipt = mutations.execute(owner, "DESIGN_VERSION_CONFIRM", requestId, hash, () -> {
            var session = lockForResult(owner.tenantId(), id);
            if (!owner.consumerId().equals(session.getConsumerId())) DesignSupport.missing();
            if (session.getConfirmedVersionId() != null) DesignSupport.conflict();
            var result = result(owner.tenantId(), session.getId(), id);
            if (!result.getTaskId().equals(session.getTaskId())) DesignSupport.conflict();
            var attempt = attempts.lock(owner.tenantId(), result.getTaskId());
            var version = mapper.version(owner.tenantId(), id);
            if (version == null || !DesignQueries.approved(result)) DesignSupport.conflict();
            snapshots.verify(version, snapshots.capture(attempt, result));
            var culture = briefs.requireCulture(owner.tenantId(), attempt.getSiteKey(), attempt.getCultureElementVersionId());
            briefs.recordConfirmation(owner.tenantId(), id, culture);
            if (mapper.confirmVersion(owner.tenantId(), id, input.version()) != 1) DesignSupport.conflict();
            if (mapper.confirmSession(owner.tenantId(), session.getId(), id) != 1) DesignSupport.conflict();
            return new ConsumerMutationService.Receipt(session.getId().toString(), session.getVersion() + 1);
        });
        return queries.get(owner, Long.valueOf(receipt.resourceId()));
    }

    private DesignRows.Session lockForResult(String tenant, Long id) {
        if (id == null || id <= 0) DesignSupport.invalid();
        Long sessionId = mapper.sessionForResult(tenant, id);
        if (sessionId == null) DesignSupport.missing();
        var row = mapper.lock(tenant, sessionId);
        if (row == null) DesignSupport.missing();
        return row;
    }

    private DesignRows.Result result(String tenant, Long sessionId, Long id) {
        return mapper.lockResults(tenant, sessionId).stream().filter(r -> r.getId().equals(id)).findFirst()
            .orElseThrow(() -> new NailBusinessException(NailErrorCode.CREATION_RESULT_NOT_FOUND));
    }

}
