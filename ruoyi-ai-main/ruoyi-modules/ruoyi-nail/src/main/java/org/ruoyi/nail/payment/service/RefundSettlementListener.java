package org.ruoyi.nail.payment.service;

import org.ruoyi.nail.payment.domain.NailRefundOrder;

/**
 * Post-settlement hook for cross-domain collaborators of a refund (after-sale resolution).
 * Contract: implementations run INSIDE the caller's settlement transaction and must not open
 * their own — the collaborator's state flip is atomic with the money settlement, closing the
 * "refund settled but after-sale stuck open" window. A missing implementation simply means no
 * collaborator is wired (admin-initiated refunds). Payment code resolves implementors through an
 * ObjectProvider and never imports collaborator classes.
 */
public interface RefundSettlementListener {

    void onRefundSettled(String tenantId, NailRefundOrder refund);
}