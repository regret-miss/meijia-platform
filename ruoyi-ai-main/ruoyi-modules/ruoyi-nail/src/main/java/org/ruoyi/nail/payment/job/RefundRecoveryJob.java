package org.ruoyi.nail.payment.job;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.nail.payment.config.PaymentProperties;
import org.ruoyi.nail.payment.service.PaymentService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Refund recovery loop (§4.7 saga): periodically converges durable APPLYING refunds whose
 * submission outcome is unknown (transport failure / crash window). Recovery is query-first —
 * the channel refund status is checked before any resubmission — and bounded by
 * nail.payment.refund-max-attempts, after which rows fail terminally for human intake instead of
 * looping forever. Scheduling is owned by the application, mirroring
 * {@code PaymentReconciliationJob} / {@code NotificationDispatcher}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "nail.trade", name = "enabled", havingValue = "true", matchIfMissing = true)
public class RefundRecoveryJob {

    private final PaymentService payments;
    private final PaymentProperties properties;

    @Scheduled(fixedDelayString = "${nail.payment.refund-recovery-delay:PT60S}")
    public void recover() {
        if (!properties.isRefundRecoveryEnabled()) {
            return;
        }
        int settled = payments.sweepStuckRefunds(properties.getRefundRecoveryBatchSize());
        if (settled > 0) {
            log.info("Refund recovery run settled stale refunds, settled={}", settled);
        }
    }
}