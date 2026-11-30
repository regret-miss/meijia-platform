package org.ruoyi.nail.creation.consumer;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.service.ConsumerMutationService;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import static org.ruoyi.nail.creation.consumer.ConsumerDesignTypes.*;

@RequiredArgsConstructor
public class ConsumerDesignSessionService {
    private final ConsumerDesignMapper mapper;
    private final DesignSupport support;
    private final DesignBriefService briefs;
    private final ConsumerMutationService mutations;
    private final DesignGenerationService generation;
    private final DesignQueries queries;

    @Transactional(rollbackFor = Exception.class)
    public SessionView create(ConsumerPrincipal owner, Create input, String requestId) {
        support.owner(owner);
        support.validate(input);
        String requestHash = support.hash(List.of(owner.tenantId(), owner.siteKey(), input));
        var receipt = mutations.execute(owner, "DESIGN_SESSION_CREATE", requestId, requestHash, () -> {
            var snapshot = briefs.resolve(owner, input);
            var row = new DesignRows.Session();
            row.setId(IdWorker.getId());
            row.setTenantId(owner.tenantId());
            row.setConsumerId(owner.consumerId());
            row.setSiteKey(owner.siteKey());
            row.setHandProfileVersionId(input.handProfileVersionId());
            row.setCultureElementVersionId(input.cultureElementVersionId());
            row.setPromptText(input.prompt());
            row.setInputSnapshot(support.encode(snapshot));
            row.setInputHash(DesignSupport.digest(row.getInputSnapshot()));
            row.setVersion(0);
            row.setAttemptNumber(0);
            mapper.insert(row);
            generation.enqueue(row, snapshot, "首次设计");
            return new ConsumerMutationService.Receipt(row.getId().toString(), 1);
        });
        return queries.get(owner, Long.valueOf(receipt.resourceId()));
    }

    @Transactional(rollbackFor = Exception.class)
    public SessionView get(ConsumerPrincipal owner, Long id) { return queries.get(owner, id); }

    /** 本人会话列表（轻量投影，不含候选图），最多 50 条。 */
    public List<SessionListItem> list(ConsumerPrincipal owner, int limit) {
        support.owner(owner);
        return mapper.listByConsumer(owner.tenantId(), owner.consumerId(), Math.min(Math.max(limit, 1), 50))
            .stream().map(session -> new SessionListItem(session.getId().toString(), session.getStatus(),
                session.getTaskId(), session.getTaskStatus(), session.getConfirmedVersionId(),
                session.getPromptText(), session.getUpdateTime()))
            .toList();
    }

    @Transactional(rollbackFor=Exception.class)
    public TaskView task(ConsumerPrincipal owner, Long taskId) { return queries.task(owner, taskId); }
}
