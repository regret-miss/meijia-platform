package org.ruoyi.nail.reception.job;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.service.AppointmentDraftService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Date;

@Component
@RequiredArgsConstructor
public class AppointmentDraftExpiryJob {
    private final AppointmentDraftService service;
    private final ReceptionProperties properties;

    @Scheduled(fixedDelayString = "${nail.reception.appointment-draft-expiry-delay:60000}")
    public void expireDrafts() {
        service.expireDue(new Date(), properties.getRecoveryBatchSize());
    }
}
