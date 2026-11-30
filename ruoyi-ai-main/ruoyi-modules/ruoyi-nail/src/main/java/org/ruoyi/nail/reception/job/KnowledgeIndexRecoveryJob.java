package org.ruoyi.nail.reception.job;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.domain.NailKnowledgeEntry;
import org.ruoyi.nail.reception.mapper.NailKnowledgeEntryMapper;
import org.ruoyi.nail.reception.rag.KnowledgeIndexDispatcher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Date;

@Component
@RequiredArgsConstructor
public class KnowledgeIndexRecoveryJob {
    private final NailKnowledgeEntryMapper entryMapper;
    private final KnowledgeIndexDispatcher dispatcher;
    private final ReceptionProperties properties;

    @Scheduled(fixedDelayString = "${nail.reception.index-recovery-interval:PT1M}")
    public void recover() {
        if (!properties.isEnabled() || !properties.getRedis().isEnabled()) {
            return;
        }
        Date staleBefore = Date.from(new Date().toInstant().minus(Duration.ofMinutes(10)));
        for (NailKnowledgeEntry candidate : entryMapper.selectIndexCandidates(staleBefore,
            properties.getRecoveryBatchSize())) {
            if (candidate.getTenantId() != null && !candidate.getTenantId().isBlank()) {
                dispatcher.dispatch(candidate.getTenantId(), candidate.getId());
            }
        }
    }
}

