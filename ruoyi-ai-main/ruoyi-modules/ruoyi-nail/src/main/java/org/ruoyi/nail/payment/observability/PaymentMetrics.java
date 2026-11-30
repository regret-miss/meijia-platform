package org.ruoyi.nail.payment.observability;

import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Refund money-path metrics (saga observability). Counters are tenant-tagged so a stuck or
 * failing refund is visible per tenant in dashboards/alerts; terminal and revert counters stay
 * distinct because their remediation paths differ (refund row repair vs order state repair).
 */
@Component
@RequiredArgsConstructor
public class PaymentMetrics {

    private static final String UNKNOWN_TENANT = "unknown";

    private final MeterRegistry registry;

    /** One channel refund submission attempt (initial or recovery resubmission). */
    public void refundSubmitted(String tenantId) {
        registry.counter("nail.payment.refund.submitted", "tenant", tenant(tenantId)).increment();
    }

    /** A refund row converged to SUCCESS. */
    public void refundSettled(String tenantId) {
        registry.counter("nail.payment.refund.settled", "tenant", tenant(tenantId)).increment();
    }

    /** A refund row converged to FAILED (definitive channel rejection or exhausted budget). */
    public void refundFailed(String tenantId) {
        registry.counter("nail.payment.refund.failed", "tenant", tenant(tenantId)).increment();
    }

    /** The order payment dimension was reverted by REFUND_CANCEL. */
    public void refundReverted(String tenantId) {
        registry.counter("nail.payment.refund.reverted", "tenant", tenant(tenantId)).increment();
    }

    /** A stale APPLYING refund was settled through the recovery scheduler. */
    public void refundRecovered(String tenantId) {
        registry.counter("nail.payment.refund.recovered", "tenant", tenant(tenantId)).increment();
    }

    /** One recovery sweep pass. */
    public void refundSweepRun() {
        registry.counter("nail.payment.refund.sweep.submitted").increment();
    }

    private static String tenant(String tenantId) {
        return tenantId == null || tenantId.isBlank() ? UNKNOWN_TENANT : tenantId;
    }
}