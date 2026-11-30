package org.ruoyi.nail.creation.consumer;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.service.ConsumerMutationService;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import static org.ruoyi.nail.creation.consumer.ConsumerDesignTypes.*;

/** Appends a newly validated design round without changing prior input snapshots or reviews. */
@RequiredArgsConstructor
public class DesignRevisionService {
    private final ConsumerDesignMapper sessions;
    private final ConsumerMutationService mutations;
    private final DesignSupport support;
    private final DesignBriefService briefs;
    private final DesignGenerationService generation;
    private final DesignQueries queries;

    @Transactional(rollbackFor=Exception.class)
    public SessionView revise(ConsumerPrincipal owner, Long sessionId, Revision input, String requestId) {
        support.owner(owner);
        support.validate(input);
        if (sessionId == null || sessionId <= 0) DesignSupport.invalid();
        String hash = support.hash(List.of(owner.tenantId(), owner.siteKey(), sessionId, input));
        var receipt = mutations.execute(owner, "DESIGN_REVISION_REQUEST", requestId, hash, () -> {
            var session = sessions.get(owner.tenantId(), owner.consumerId(), sessionId);
            if (session == null) DesignSupport.missing();
            if (session.getVersion() != input.version() || session.getConfirmedVersionId() != null
                || "CANCELLED".equals(session.getStatus()) || session.getTaskStatus() == null
                || !List.of("SUCCEEDED","PARTIAL_SUCCEEDED","FAILED","CANCELLED").contains(session.getTaskStatus())) {
                DesignSupport.conflict();
            }
            var snapshot = briefs.resolve(owner, input.input());
            generation.enqueue(session, snapshot, input.reason());
            return new ConsumerMutationService.Receipt(sessionId.toString(), session.getVersion() + 1);
        });
        return queries.get(owner, Long.valueOf(receipt.resourceId()));
    }
}
