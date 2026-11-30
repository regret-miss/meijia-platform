package org.ruoyi.nail.payment.domain;

import lombok.Data;

import java.util.Date;

/** Independent refund order; repeated requests return the original refund_no. */
@Data
public class NailRefundOrder {
    private Long id;
    private String tenantId;
    private Long orderId;
    private Long transactionId;
    private String refundNo;
    private Long amount;
    private String status;
    private String reason;
    private String refundRequestId;
    private String providerRefundId;
    private String notifyId;
    private String operatorType;
    private Long operatorId;
    /** Linked after-sale id (V062); null for admin-initiated refunds. */
    private Long afterSaleId;
    /** Channel-submission attempts consumed by the recovery scheduler (V062). */
    private Integer attemptCount;
    /** Next scheduler processing time (V062); null = due. */
    private Date nextAttemptTime;
    private Date appliedTime;
    private Date settledTime;
    private Integer version;
    private Date createTime;
    private Date updateTime;
}
