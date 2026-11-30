package org.ruoyi.nail.artisan.job;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.nail.artisan.config.ArtisanProperties;
import org.ruoyi.nail.artisan.service.AssignmentService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Flips overdue OFFERED assignments to EXPIRED and returns their orders to the unassigned pool. */
@Slf4j
@Component
@RequiredArgsConstructor
public class AssignmentExpiryJob {

    private final AssignmentService assignmentService;
    private final ArtisanProperties properties;

    @Scheduled(fixedDelayString = "${nail.artisan.expire-interval:PT60S}")
    public void expireOverdueOffers() {
        if (!properties.isEnabled()) {
            return;
        }
        int expired = assignmentService.expireOverdue();
        if (expired > 0) {
            log.info("Expired {} overdue assignment offers", expired);
        }
    }
}
