package org.ruoyi.nail.reception.job;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.service.KnowledgeGovernanceService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Date;

@Component
@RequiredArgsConstructor
public class KnowledgeExpiryJob {
    private final KnowledgeGovernanceService governanceService;
    private final ReceptionProperties properties;

    @Scheduled(fixedDelayString = "${nail.reception.knowledge-expiry-delay:60000}")
    public void expireKnowledge() {
        governanceService.expireDue(new Date(), properties.getRecoveryBatchSize());
    }
}
