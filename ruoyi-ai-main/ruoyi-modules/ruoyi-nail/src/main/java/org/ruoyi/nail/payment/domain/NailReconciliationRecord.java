package org.ruoyi.nail.payment.domain;

import lombok.Data;

import java.time.LocalDate;
import java.util.Date;

/** Daily local vs provider settlement diff; manual resolution only. */
@Data
public class NailReconciliationRecord {
    private Long id;
    private String tenantId;
    private LocalDate bizDate;
    private String provider;
    private Long expectedAmount;
    private Long actualAmount;
    private Long diffAmount;
    private String status;
    private String detail;
    private Long resolvedBy;
    private Date resolvedTime;
    private Date createTime;
}
