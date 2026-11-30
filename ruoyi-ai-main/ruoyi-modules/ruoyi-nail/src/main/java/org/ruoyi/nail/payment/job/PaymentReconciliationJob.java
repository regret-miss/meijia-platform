package org.ruoyi.nail.payment.job;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.nail.payment.config.PaymentProperties;
import org.ruoyi.nail.payment.service.PaymentService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

/**
 * Payment reconciliation loop (§4.7): periodically queries the provider for unsettled payment
 * orders (lost-callback recovery) and builds the previous business day's reconciliation records
 * from the provider bill. Human-judgment differences are never auto-overwritten — a DIFF record
 * only surfaces on the reconciliation page; ordering the schedule is owned by the application,
 * mirroring {@code NotificationDispatcher}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "nail.trade", name = "enabled", havingValue = "true", matchIfMissing = true)
public class PaymentReconciliationJob {

    private final PaymentService payments;
    private final PaymentProperties properties;

    @Scheduled(fixedDelayString = "${nail.payment.reconcile-delay:PT1H}")
    public void reconcile() {
        if (!properties.isReconcileEnabled()) {
            return;
        }
        int settled = payments.sweepUnsettledPayments(properties.getQuerySweepBatchSize());
        LocalDate previousDay = LocalDate.now().minusDays(1);
        int records = 0;
        try {
            records = payments.autoReconcile(previousDay);
        } catch (RuntimeException failure) {
            log.error("Payment auto reconciliation failed, bizDate={}", previousDay, failure);
        }
        if (settled > 0 || records > 0) {
            log.info("Payment reconciliation run complete, settled={}, reconciliationRecords={}, bizDate={}",
                settled, records, previousDay);
        }
    }
}