package org.ruoyi.nail.payment.domain;

import lombok.Data;

import java.util.Date;

/** Raw callback ledger; every provider notification lands here before business handling. */
@Data
public class NailPaymentNotification {
    private Long id;
    private String tenantId;
    private String provider;
    private String notifyId;
    private String kind;
    private String payload;
    private String outcome;
    private Boolean signatureValid;
    private Date createTime;
}
