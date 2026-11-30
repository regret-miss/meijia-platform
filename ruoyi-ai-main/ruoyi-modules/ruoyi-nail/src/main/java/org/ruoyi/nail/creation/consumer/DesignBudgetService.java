package org.ruoyi.nail.creation.consumer;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.creation.domain.CreationTask;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;
import java.time.LocalDate;

/** Reserves an estimated model-call charge before network I/O. No transaction spans the provider call. */
@RequiredArgsConstructor
public class DesignBudgetService {
    private final DesignBudgetMapper mapper;
    private final ConsumerDesignMapper sessions;
    private final ConsumerDesignProperties properties;
    private final Clock clock;

    public record Admission(boolean consumerTask, Long callId, String denial) {
        public boolean allowed() { return denial == null; }
    }

    @Transactional(propagation=Propagation.REQUIRES_NEW, rollbackFor=Exception.class)
    public Admission reserve(CreationTask task,int output,String provider,String model) {
        String tenant = task.getTenantId();
        Long sessionId = mapper.session(tenant,task.getId());
        if (sessionId == null) return new Admission(false,null,null);
        var session = sessions.lock(tenant,sessionId);
        var current = mapper.lockTask(tenant,task.getId());
        if (current == null || !"RUNNING".equals(current.getStatus()) || !current.getRetryCount().equals(task.getRetryCount())
            || !task.getId().equals(session.getTaskId()) || session.getConfirmedVersionId()!=null || "CANCELLED".equals(session.getStatus())) {
            return new Admission(true,null,"STALE_TASK");
        }
        if (mapper.lockHandoff(tenant,task.getId()) != null) return new Admission(true,null,"HUMAN_REQUIRED");
        var policy = properties.getBudgets().get(tenant);
        Integer cost = policy == null ? null : policy.price(provider,model);
        if (cost == null || cost<0 || policy.getDailyLimitCent()<0 || policy.getDailyMaxCalls()<1) {
            return deny(task,sessionId,"BUDGET_UNCONFIGURED");
        }
        // A crash after admission may have reached the provider. Recovery must not silently buy the same output again.
        if (mapper.uncertainOrDuplicate(tenant,task.getId(),output,task.getRetryCount(),provider,model)>0) {
            return deny(task,sessionId,"CALL_RECONCILIATION");
        }
        LocalDate day = LocalDate.now(clock);
        mapper.ensureBudget(tenant,day);
        var budget = mapper.lockBudget(tenant,day);
        if (budget.getInvocationCount()>=policy.getDailyMaxCalls() || cost>policy.getDailyLimitCent()-budget.getEstimatedCostCent()) {
            return deny(task,sessionId,"BUDGET_EXHAUSTED");
        }
        Long id = IdWorker.getId();
        mapper.spend(tenant,day,cost);
        mapper.recordCall(id,tenant,sessionId,task.getId(),output,task.getRetryCount(),provider,model,day,cost,policy.getDailyLimitCent());
        mapper.addTaskCost(tenant,task.getId(),cost);
        return new Admission(true,id,null);
    }

    private Admission deny(CreationTask task,Long session,String reason) {
        mapper.handoff(task.getTenantId(),session,task.getId(),reason);
        return new Admission(true,null,reason);
    }

    @Transactional(propagation=Propagation.REQUIRES_NEW, rollbackFor=Exception.class)
    public void finish(Long id,boolean succeeded,long duration) {
        if (id != null) mapper.finish(id,succeeded?"SUCCEEDED":"FAILED",Math.max(0,duration));
    }
}
