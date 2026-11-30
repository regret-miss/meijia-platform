package org.ruoyi.nail.touch.job;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.touch.config.TouchProperties;
import org.ruoyi.nail.touch.domain.NailTouchTask;
import org.ruoyi.nail.touch.domain.TouchTaskStatus;
import org.ruoyi.nail.touch.gateway.TouchDeliveryCommand;
import org.ruoyi.nail.touch.gateway.TouchDeliveryGatewayRouter;
import org.ruoyi.nail.touch.mapper.NailTouchTaskMapper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class TouchDispatchJob {
    private final NailTouchTaskMapper taskMapper;
    private final TouchDeliveryGatewayRouter gatewayRouter;
    private final TouchProperties properties;

    @Scheduled(fixedDelayString = "${nail.touch.dispatch-interval:PT10S}")
    public void dispatchDueTasks() {
        if (!properties.isEnabled()) {
            return;
        }
        Date now = new Date();
        Date staleBefore = Date.from(now.toInstant().minus(properties.getSendingTimeout()));
        List<NailTouchTask> candidates = taskMapper.selectDispatchCandidates(
            now, staleBefore, properties.getDispatchBatchSize());
        for (NailTouchTask candidate : candidates) {
            if (candidate.getTenantId() == null || candidate.getTenantId().isBlank()) {
                log.error("Skipping touch task without tenant, taskId={}", candidate.getId());
                continue;
            }
            TenantHelper.dynamic(candidate.getTenantId(), () -> dispatchCandidate(candidate, staleBefore));
        }
    }

    private void dispatchCandidate(NailTouchTask candidate, Date staleBefore) {
        Date now = new Date();
        if (TouchTaskStatus.SENDING.name().equals(candidate.getStatus())) {
            taskMapper.recoverStaleSending(candidate.getTenantId(), candidate.getId(), staleBefore, now);
        }
        if (taskMapper.claimForSending(candidate.getTenantId(), candidate.getId(), now) != 1) {
            return;
        }
        NailTouchTask task = taskMapper.selectOne(Wrappers.<NailTouchTask>lambdaQuery()
            .eq(NailTouchTask::getTenantId, candidate.getTenantId())
            .eq(NailTouchTask::getId, candidate.getId())
            .last("limit 1"), false);
        // A cancellation racing with claim wins because both completion updates require SENDING.
        if (task == null || !TouchTaskStatus.SENDING.name().equals(task.getStatus())) {
            return;
        }
        try {
            gatewayRouter.deliver(new TouchDeliveryCommand(task.getId(), task.getTenantId(),
                task.getIdempotencyKey(), task.getCustomerId(), task.getChannelCode(),
                task.getTaskType(), task.getPayloadJson()));
            taskMapper.markDelivered(task.getTenantId(), task.getId(), new Date());
        } catch (RuntimeException failure) {
            markFailure(task, failure);
        }
    }

    private void markFailure(NailTouchTask task, RuntimeException failure) {
        int attempts = task.getAttemptCount() == null ? 1 : task.getAttemptCount();
        int maxAttempts = task.getMaxAttempts() == null ? properties.getMaxAttempts() : task.getMaxAttempts();
        Date now = new Date();
        Date nextAttempt = attempts >= maxAttempts ? null
            : Date.from(now.toInstant().plus(retryDelay(attempts)));
        String reason = safeFailure(failure);
        if (taskMapper.markFailed(task.getTenantId(), task.getId(), reason, nextAttempt, now) != 1) {
            return;
        }
        if (nextAttempt == null) {
            log.error("Touch task exhausted retries, tenantId={}, taskId={}, attempts={}, type={}",
                task.getTenantId(), task.getId(), attempts, task.getTaskType());
        } else {
            log.warn("Touch task failed and will retry, tenantId={}, taskId={}, attempt={}, nextAttempt={}",
                task.getTenantId(), task.getId(), attempts, nextAttempt);
        }
    }

    static Duration retryDelay(int failedAttempt) {
        if (failedAttempt <= 1) {
            return Duration.ofMinutes(1);
        }
        if (failedAttempt == 2) {
            return Duration.ofMinutes(5);
        }
        return Duration.ofMinutes(30);
    }

    static String safeFailure(Throwable failure) {
        String raw = failure == null ? "" : failure.getMessage();
        if (raw == null || raw.isBlank()) {
            return "触达渠道返回未知错误";
        }
        String sanitized = raw
            .replaceAll("(?i)(token|authorization|secret|api[-_ ]?key)\\s*[:=]\\s*\\S+", "$1=[REDACTED]")
            .replaceAll("https?://\\S+", "[URL_REDACTED]");
        return sanitized.length() <= 500 ? sanitized : sanitized.substring(0, 500);
    }
}

