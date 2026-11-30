package org.ruoyi.nail.payment.domain;

import lombok.Data;

/** Sweep candidate: an unsettled payment order picked across tenants by the reconciliation job. */
@Data
public class NailPaymentQueryCandidate {
    private Long id;
    private String tenantId;
}