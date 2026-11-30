package org.ruoyi.nail.payment.domain;

import lombok.Data;

/** A (tenant, provider) scope that settled payments on a business day and may need a reconciliation record. */
@Data
public class ReconciliationCandidate {
    private String tenantId;
    private String provider;
}