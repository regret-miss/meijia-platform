package org.ruoyi.nail.reception.job;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.domain.NailChannelMessage;
import org.ruoyi.nail.reception.mapper.NailChannelMessageMapper;
import org.ruoyi.nail.reception.service.ReceptionMessageDispatcher;
import org.ruoyi.nail.reception.observability.ReceptionMetrics;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;

@Slf4j
@Component
@RequiredArgsConstructor
public class ReceptionRecoveryJob {
    private final NailChannelMessageMapper messageMapper;
    private final ReceptionMessageDispatcher dispatcher;
    private final ReceptionProperties properties;
    private final ReceptionMetrics metrics;

    @Scheduled(fixedDelayString = "${nail.reception.recovery-interval:PT15S}")
    public void recover() {
        if (!properties.isEnabled()) {
            return;
        }
        Date now = new Date();
        int deadLettered = messageMapper.deadLetterExhaustedLeases(now);
        if (deadLettered > 0) {
            metrics.event("lease_expired_dead_letter", "all", deadLettered);
            log.error("Reception messages moved to dead letter after exhausted leases, count={}", deadLettered);
        }
        List<NailChannelMessage> candidates = messageMapper.selectRecoveryCandidates(now,
            properties.getRecoveryBatchSize());
        for (NailChannelMessage candidate : candidates) {
            if (candidate.getTenantId() == null || candidate.getTenantId().isBlank()) {
                log.error("Skipping reception message without tenant, messageId={}", candidate.getId());
                continue;
            }
            try {
                dispatcher.dispatch(candidate.getTenantId(), candidate.getId());
            } catch (RejectedExecutionException saturated) {
                log.warn("Reception executor is saturated; pending messages remain durable");
                return;
            }
        }
    }
}
