package org.ruoyi.nail.payment.domain;

import lombok.Data;

import java.util.Date;

/** Successful payment fact; duplicate notifications dedupe on notify_id. */
@Data
public class NailPaymentTransaction {
    private Long id;
    private String tenantId;
    private Long paymentOrderId;
    private Long orderId;
    private String provider;
    private String providerTxnId;
    private Long amount;
    private Long refundedAmount;
    private String status;
    private String notifyId;
    private Date paidTime;
    private Date createTime;
}
