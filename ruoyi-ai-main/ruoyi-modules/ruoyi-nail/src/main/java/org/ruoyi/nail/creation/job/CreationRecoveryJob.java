package org.ruoyi.nail.creation.job;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.creation.config.CreationProperties;
import org.ruoyi.nail.creation.domain.CreationTask;
import org.ruoyi.nail.creation.domain.enums.CreationTaskStatus;
import org.ruoyi.nail.creation.mapper.CreationTaskMapper;
import org.ruoyi.nail.creation.service.CreationTaskDispatcher;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Date;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class CreationRecoveryJob {

    private static final int RECOVERY_BATCH_SIZE = 200;

    private final CreationTaskMapper taskMapper;
    private final CreationTaskDispatcher dispatcher;
    private final CreationProperties properties;

    @EventListener(ApplicationReadyEvent.class)
    public void recoverOnStartup() {
        recover();
    }

    @Scheduled(fixedDelayString = "${nail.creation.recovery-interval:PT1M}")
    public void recover() {
        if (!properties.isEnabled()) {
            return;
        }
        Date now = new Date();
        Date staleBefore = Date.from(Instant.ofEpochMilli(now.getTime()).minus(properties.getTaskTimeout()));
        List<CreationTask> tasks = taskMapper.selectRecoverableTasks(staleBefore, RECOVERY_BATCH_SIZE);
        for (CreationTask task : tasks) {
            if (task.getTenantId() == null || task.getTenantId().isBlank()) {
                log.error("Skipping recoverable creation task without tenant, taskId={}", task.getId());
                continue;
            }
            TenantHelper.dynamic(task.getTenantId(), () -> recoverTask(task, staleBefore, now));
        }
    }

    private void recoverTask(CreationTask task, Date staleBefore, Date now) {
        if (CreationTaskStatus.QUEUED.name().equals(task.getStatus())) {
            dispatcher.dispatch(task.getTenantId(), task.getId());
            return;
        }
        int requeued = taskMapper.requeueStaleTask(task.getTenantId(), task.getId(), staleBefore,
            properties.getRetryMax(), now);
        if (requeued > 0) {
            dispatcher.dispatch(task.getTenantId(), task.getId());
            return;
        }
        taskMapper.failExhaustedStaleTask(task.getTenantId(), task.getId(), staleBefore,
            properties.getRetryMax(), now);
    }
}
