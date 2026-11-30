package org.ruoyi.nail.creation.consumer;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.creation.media.CreationMediaStorage;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import java.util.List;
import static org.ruoyi.nail.creation.consumer.ConsumerDesignTypes.*;

/** Owner-scoped projection of current and historical rounds; history never restores confirmation eligibility. */
@RequiredArgsConstructor
public class DesignQueries {
    private final ConsumerDesignMapper mapper;
    private final DesignSupport support;
    private final DesignBriefService briefs;
    private final CreationMediaStorage media;
    private final DesignAttemptMapper attempts;
    private final DesignSnapshots snapshots;
    private final ConsumerDesignProperties policy;

    public SessionView get(ConsumerPrincipal owner, Long id) {
        support.owner(owner);
        var session = mapper.get(owner.tenantId(), owner.consumerId(), id);
        if (session == null) DesignSupport.missing();
        var history = history(session);
        var current = history.stream().filter(TaskView::current).findFirst().orElseThrow(() ->
            new NailBusinessException(NailErrorCode.CREATION_TASK_NOT_FOUND));
        String status = session.getStatus();
        if (!List.of("CONFIRMED", "CANCELLED").contains(status) && current.handoffState()!=null) status = "HUMAN_REQUIRED";
        else if (!List.of("CONFIRMED", "CANCELLED").contains(status)) {
            status = switch (current.status()) {
                case "SUCCEEDED", "PARTIAL_SUCCEEDED" -> "REVIEW";
                default -> current.status();
            };
        }
        return new SessionView(session.getId().toString(), status, session.getVersion(), current.prompt(),
            current.handProfileVersionId(), current.cultureElementVersionId(), session.getTaskId(), current.status(),
            current.failureHint(), current.candidates(), Math.max(0, policy.getMaxAttemptsPerSession()-session.getAttemptNumber()), history);
    }

    public TaskView task(ConsumerPrincipal owner, Long taskId) {
        support.owner(owner);
        Long sessionId = attempts.ownerSession(owner.tenantId(), owner.consumerId(), taskId);
        if (sessionId == null) DesignSupport.missing();
        var session = mapper.get(owner.tenantId(), owner.consumerId(), sessionId);
        if (session == null) DesignSupport.missing();
        return history(session).stream().filter(task -> task.taskId().equals(taskId.toString())).findFirst()
            .orElseThrow(() -> new NailBusinessException(NailErrorCode.CREATION_TASK_NOT_FOUND));
    }

    private List<TaskView> history(DesignRows.Session session) {
        var rounds = attempts.history(session.getTenantId(), session.getId());
        var results = mapper.lockResults(session.getTenantId(), session.getId());
        return rounds.stream().map(round -> {
            var input = snapshots.input(round).input();
            boolean current = round.getTaskId().equals(session.getTaskId());
            var candidates = results.stream().filter(result -> result.getTaskId().equals(round.getTaskId()))
                .map(result -> consumerCandidate(session, round, result, current)).toList();
            String hint = failureHint(round.getTaskStatus(), candidates);
            if (round.getHandoffState()!=null) hint = "自动生成已暂停，已进入人工设计处理队列";
            return new TaskView(session.getId().toString(), round.getTaskId().toString(), round.getAttemptNumber(), current,
                round.getTaskStatus(), input.prompt(), round.getReason(), round.getHandProfileVersionId(), round.getCultureElementVersionId(), hint, candidates,
                round.getHandoffState(),round.getHandoffReason());
        }).toList();
    }

    private Candidate consumerCandidate(DesignRows.Session session, DesignRows.Attempt attempt, DesignRows.Result result, boolean current) {
        boolean passed = approved(result);
        String availability = passed ? "AVAILABLE" : rejected(result) ? "REJECTED" : "PENDING_REVIEW";
        if (passed) {
            try {
                snapshots.verify(mapper.version(session.getTenantId(), result.getId()), snapshots.capture(attempt, result));
                briefs.requireCulture(session.getTenantId(), attempt.getSiteKey(), attempt.getCultureElementVersionId());
            } catch (NailBusinessException e) {
                if (e.getErrorCode() == NailErrorCode.CREATION_RESULT_INTEGRITY_FAILED) availability = "RESULT_UNAVAILABLE";
                else if (List.of(NailErrorCode.CULTURE_LICENSE_DENIED, NailErrorCode.CULTURE_NOT_FOUND,
                    NailErrorCode.CONSUMER_SITE_INVALID).contains(e.getErrorCode())) availability = "LICENSE_UNAVAILABLE";
                else throw e;
            }
        }
        boolean accessible = "AVAILABLE".equals(availability);
        String preview = accessible ? media.resolvePreviewUrl(result.getObjectKey()) : null;
        if (accessible && !current) availability = "SUPERSEDED";
        if (accessible && result.getConfirmedTime() != null) availability = "CONFIRMED";
        return project(result, accessible && current && session.getConfirmedVersionId() == null
            && !"CANCELLED".equals(session.getStatus()), preview, availability);
    }

    /** Administrative reviewers may inspect candidates before approval; consumers use consumerCandidate. */
    public Candidate candidate(DesignRows.Result row, boolean reviewer, boolean activeUnconfirmed) {
        boolean passed = approved(row);
        return project(row, passed && activeUnconfirmed, reviewer || passed ? media.resolvePreviewUrl(row.getObjectKey()) : null,
            row.getConfirmedTime() != null ? "CONFIRMED" : passed ? activeUnconfirmed ? "AVAILABLE" : "SUPERSEDED" : rejected(row) ? "REJECTED" : "PENDING_REVIEW");
    }

    private Candidate project(DesignRows.Result row, boolean confirmable, String preview, String availability) {
        return new Candidate(row.getId().toString(), row.getLockVersion() == null ? 0 : row.getLockVersion(),
            row.getCultureReview() == null ? "PENDING" : row.getCultureReview(),
            row.getCraftReview() == null ? "PENDING" : row.getCraftReview(),
            confirmable && row.getConfirmedTime() == null, row.getConfirmedTime() != null, preview, availability);
    }

    private String failureHint(String status, List<Candidate> candidates) {
        if ("FAILED".equals(status)) return "生成未完成，可申请改稿或联系人工设计服务";
        if (candidates.stream().anyMatch(c -> "LICENSE_UNAVAILABLE".equals(c.availability()))) return "文化授权当前不可用，请选择其他文化元素";
        if (candidates.stream().anyMatch(c -> "RESULT_UNAVAILABLE".equals(c.availability()))) return "设计结果暂不可用，请联系服务人员核查";
        if (candidates.stream().anyMatch(c -> "REJECTED".equals(c.availability()))) return "设计未通过审核，请申请改稿";
        return null;
    }

    static boolean approved(DesignRows.Result row) { return "APPROVE".equals(row.getCultureReview()) && "APPROVE".equals(row.getCraftReview()); }
    private static boolean rejected(DesignRows.Result row) { return "REJECT".equals(row.getCultureReview()) || "REJECT".equals(row.getCraftReview()); }
}
