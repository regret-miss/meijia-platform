package org.ruoyi.nail.aftersale.domain;

import lombok.Data;

import java.util.Date;

/** Manual responsibility ruling; P0 keeps human judgment, the outcome drives refund/redo. */
@Data
public class NailResponsibilityDecision {
    private Long id;
    private String tenantId;
    private Long afterSaleId;
    private String responsibility;
    private String decision;
    private Long refundAmount;
    private String note;
    private Long decidedBy;
    private String requestId;
    private Date createTime;
}
