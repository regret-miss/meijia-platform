package org.ruoyi.nail.reception.job;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.domain.NailHandoffTask;
import org.ruoyi.nail.reception.mapper.NailHandoffTaskMapper;
import org.ruoyi.nail.reception.mapper.NailConversationTransitionMapper;
import org.ruoyi.nail.reception.domain.NailConversationTransition;
import org.ruoyi.nail.reception.service.ReceptionHashes;
import org.ruoyi.nail.reception.service.ReceptionTenantModeService;
import org.ruoyi.nail.reception.observability.ReceptionMetrics;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Date;

@Slf4j
@Component
@RequiredArgsConstructor
public class HandoffSlaEscalationJob {
    private final NailHandoffTaskMapper handoffMapper;
    private final ReceptionProperties properties;
    private final ReceptionMetrics metrics;
    private final NailConversationTransitionMapper transitionMapper;
    private final ReceptionTenantModeService tenantModeService;

    @Scheduled(fixedDelayString = "${nail.reception.handoff-sla-scan-interval:PT30S}")
    public void escalate() {
        if (!properties.isEnabled()) {
            return;
        }
        Date now = new Date();
        for (NailHandoffTask task : handoffMapper.selectSlaBreaches(now, properties.getRecoveryBatchSize())) {
            if (task.getTenantId() == null || task.getTenantId().isBlank()) {
                continue;
            }
            TenantHelper.dynamic(task.getTenantId(), () -> escalateOne(task, now));
        }
    }

    private void escalateOne(NailHandoffTask task, Date now) {
        // 升级对象按租户解析：租户模式表配置优先，未配置回退全局默认，避免跨店误升级。
        Long tenantAssignee = tenantModeService.escalationAssignee(task.getTenantId());
        Long assigneeId = tenantAssignee != null ? tenantAssignee
            : properties.getHandoffEscalationAssigneeId();
        var update = Wrappers.<NailHandoffTask>lambdaUpdate()
            .eq(NailHandoffTask::getTenantId, task.getTenantId()).eq(NailHandoffTask::getId, task.getId())
            .in(NailHandoffTask::getStatus, "OPEN", "ASSIGNED")
            .eq(NailHandoffTask::getEscalationLevel, 0)
            .set(NailHandoffTask::getEscalationLevel, 1)
            .set(NailHandoffTask::getEscalatedTime, now)
            .set(NailHandoffTask::getUpdateTime, now);
        if (assigneeId != null) {
            update.set(NailHandoffTask::getAssigneeId, assigneeId)
                .set(NailHandoffTask::getStatus, "ASSIGNED")
                .set(NailHandoffTask::getAssignedTime, now);
        }
        if (handoffMapper.update(null, update) == 1) {
            NailConversationTransition transition = new NailConversationTransition();
            transition.setTenantId(task.getTenantId());
            transition.setConversationId(task.getConversationId());
            transition.setHandoffTaskId(task.getId());
            transition.setRequestId(ReceptionHashes.stableRequestId("handoff-sla", task.getTenantId(),
                String.valueOf(task.getId()), String.valueOf(task.getFirstResponseDeadline().getTime())));
            transition.setRequestHash(ReceptionHashes.sha256("HANDOFF_SLA_ESCALATE",
                String.valueOf(task.getId()), String.valueOf(task.getFirstResponseDeadline().getTime())));
            transition.setAction("HANDOFF_SLA_ESCALATE");
            transition.setFromStatus("HANDOFF");
            transition.setToStatus("HANDOFF");
            transition.setOperatorId(null);
            transition.setReason("人工接管首次响应超时，已自动升级");
            transitionMapper.insert(transition);
            metrics.event("handoff_sla_escalated", task.getTenantId());
            log.warn("Reception handoff SLA breached and escalated, tenantId={}, taskId={}, assigned={}",
                task.getTenantId(), task.getId(), tenantAssignee != null ? "tenant:" + tenantAssignee
                    : properties.getHandoffEscalationAssigneeId() != null
                        ? "global:" + properties.getHandoffEscalationAssigneeId() : "none");
        }
    }
}
