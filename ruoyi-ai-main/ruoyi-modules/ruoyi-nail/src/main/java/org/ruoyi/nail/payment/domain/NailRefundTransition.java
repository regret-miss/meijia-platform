package org.ruoyi.nail.payment.domain;

import lombok.Data;

import java.util.Date;

/**
 * Append-only refund status audit (V062), mirroring the nail_order_transition pattern: every
 * flip (APPLY / SUBMIT / SETTLE / FAIL / defense against unknown outcomes) is recorded with its
 * idempotency request key so a refund's full money-path history is reconstructible for auditors.
 */
@Data
public class NailRefundTransition {
    private Long id;
    private String tenantId;
    private Long refundId;
    private String fromStatus;
    private String toStatus;
    private String operation;
    private String requestId;
    private String operatorType;
    private Long operatorId;
    private String detail;
    private Date createTime;
}