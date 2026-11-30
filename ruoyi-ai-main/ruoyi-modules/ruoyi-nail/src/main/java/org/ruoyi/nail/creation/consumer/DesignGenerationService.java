package org.ruoyi.nail.creation.consumer;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import org.ruoyi.nail.creation.config.CreationProperties;
import org.ruoyi.nail.creation.domain.CreationReference;
import org.ruoyi.nail.creation.mapper.CreationReferenceMapper;
import org.ruoyi.nail.creation.mapper.CreationTaskMapper;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Shared initial/revision submission. Caller owns the session lock and consumer idempotency receipt. */
public class DesignGenerationService {
    private final ConsumerDesignMapper sessions;
    private final DesignAttemptMapper attempts;
    private final CreationTaskMapper tasks;
    private final CreationReferenceMapper references;
    private final DesignTaskFactory factory;
    private final DesignTaskSubmission submission;
    private final DesignBriefService briefs;
    private final DesignSupport support;
    private final CreationProperties creation;
    private final ConsumerDesignProperties policy;

    public DesignGenerationService(ConsumerDesignMapper sessions, DesignAttemptMapper attempts,
                                   CreationTaskMapper tasks, DesignTaskFactory factory,
                                   DesignTaskSubmission submission, DesignBriefService briefs,
                                   DesignSupport support, CreationProperties creation,
                                   ConsumerDesignProperties policy) {
        this(sessions, attempts, tasks, null, factory, submission, briefs, support, creation, policy);
    }

    public DesignGenerationService(ConsumerDesignMapper sessions, DesignAttemptMapper attempts,
                                   CreationTaskMapper tasks, CreationReferenceMapper references,
                                   DesignTaskFactory factory, DesignTaskSubmission submission,
                                   DesignBriefService briefs, DesignSupport support,
                                   CreationProperties creation, ConsumerDesignProperties policy) {
        this.sessions = sessions;
        this.attempts = attempts;
        this.tasks = tasks;
        this.references = references;
        this.factory = factory;
        this.submission = submission;
        this.briefs = briefs;
        this.support = support;
        this.creation = creation;
        this.policy = policy;
    }

    @Transactional(propagation=Propagation.MANDATORY, rollbackFor=Exception.class)
    public Long enqueue(DesignRows.Session session, DesignBriefService.InputSnapshot snapshot, String reason) {
        if (!creation.isEnabled()) throw new NailBusinessException(NailErrorCode.FEATURE_DISABLED);
        if (session.getAttemptNumber() >= policy.getMaxAttemptsPerSession()) {
            throw new NailBusinessException(NailErrorCode.DESIGN_REVISION_LIMIT);
        }
        DesignRows.Result previousResult = findPreviousResult(session);
        boolean hasReference = previousResult != null && references != null
            && previousResult.getObjectKey() != null && !previousResult.getObjectKey().isBlank();
        Long taskId = IdWorker.getId();
        String snapshotJson = support.encode(snapshot);
        String hash = DesignSupport.digest(snapshotJson);
        var task = factory.create(session.getTenantId(), session.getId(), taskId, snapshot, hash, reason, hasReference);
        tasks.insert(task);
        if (hasReference) {
            CreationReference ref = new CreationReference();
            ref.setTenantId(session.getTenantId());
            ref.setTaskId(taskId);
            ref.setReferenceType("PREVIOUS_RESULT");
            ref.setAssetId(previousResult.getId());
            ref.setObjectKeySnapshot(previousResult.getObjectKey());
            ref.setCopyrightStatusSnapshot("ORIGINAL");
            ref.setSort(0);
            references.insert(ref);
        }
        var attempt = new DesignRows.Attempt();
        attempt.setTaskId(taskId);
        attempt.setTenantId(session.getTenantId());
        attempt.setSessionId(session.getId());
        attempt.setAttemptNumber(session.getAttemptNumber() + 1);
        attempt.setSiteKey(snapshot.siteKey());
        attempt.setHandProfileVersionId(snapshot.input().handProfileVersionId());
        attempt.setCultureElementVersionId(snapshot.input().cultureElementVersionId());
        attempt.setInputSnapshot(snapshotJson);
        attempt.setInputHash(hash);
        attempt.setReason(reason);
        attempts.insert(attempt);
        // Each generation round is a separate licensed use; a previous round's receipt cannot authorize a new call.
        briefs.recordUsage(session.getTenantId(), taskId, snapshot.culture());
        if (sessions.attachTask(session.getTenantId(), session.getId(), taskId, session.getVersion()) != 1) DesignSupport.conflict();
        submission.afterCommit(session.getTenantId(), taskId);
        return taskId;
    }

    private DesignRows.Result findPreviousResult(DesignRows.Session session) {
        if (session.getAttemptNumber() <= 0 || references == null) {
            return null;
        }
        List<DesignRows.Result> results = sessions.results(session.getTenantId(), session.getId());
        if (results == null || results.isEmpty()) {
            return null;
        }
        return results.get(results.size() - 1);
    }
}
