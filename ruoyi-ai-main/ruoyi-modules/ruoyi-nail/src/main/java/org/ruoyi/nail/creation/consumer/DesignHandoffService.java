package org.ruoyi.nail.creation.consumer;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.shared.request.NailRequestIds;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

/** Human queue ownership is separate from approval: claiming work never marks a design as reviewed. */
@RequiredArgsConstructor
public class DesignHandoffService {
    private final DesignBudgetMapper mapper;
    private final ConsumerDesignMapper sessions;
    private final DesignSupport support;

    public record Item(String taskId,String sessionId,String reason,String state,String operatorId,int version) { }

    public List<Item> queue(String tenant,Long after) {
        DesignSupport.tenant(tenant);
        if (after==null || after<0) DesignSupport.invalid();
        return mapper.queue(tenant,after).stream().map(this::view).toList();
    }

    @Transactional(rollbackFor=Exception.class)
    public Item claim(String tenant,Long actor,Long task,ConsumerDesignTypes.Command input,String request) {
        DesignSupport.tenant(tenant); support.validate(input); NailRequestIds.requireValid(request);
        if (actor==null || actor<=0 || task==null || task<=0) DesignSupport.invalid();
        Long sessionId = mapper.session(tenant,task);
        if (sessionId==null) DesignSupport.missing();
        var session = sessions.lock(tenant,sessionId);
        if (!task.equals(session.getTaskId()) || session.getConfirmedVersionId()!=null) DesignSupport.conflict();
        var handoff = mapper.lockHandoff(tenant,task);
        if (handoff==null) DesignSupport.missing();
        if ("CLAIMED".equals(handoff.getState()) && actor.equals(handoff.getOperatorId())
            && request.equals(handoff.getClaimRequestId()) && handoff.getVersion()==input.version()+1) return view(handoff);
        if (mapper.claim(tenant,task,actor,input.version(),request)!=1) DesignSupport.conflict();
        return view(mapper.lockHandoff(tenant,task));
    }

    private Item view(DesignBudgetMapper.Handoff row) {
        return new Item(row.getTaskId().toString(),row.getSessionId().toString(),row.getReason(),row.getState(),
            row.getOperatorId()==null?null:row.getOperatorId().toString(),row.getVersion());
    }
}
