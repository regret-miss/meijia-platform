package org.ruoyi.nail.payment.service;

/**
 * Cross-domain check for admin-initiated refunds: refuses a direct refund while the order still
 * has an open after-sale case, because that case can never close afterwards (its settlement
 * linkage only exists on refunds created through the after-sale resolution flow). Implemented by
 * the after-sale domain; a missing implementation means no guard is wired and direct refunds are
 * always allowed. Returns a human-readable blocking reason, or null to allow.
 */
public interface RefundAfterSaleGuard {

    String blockingReason(String tenantId, Long orderId);
}