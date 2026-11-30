package org.ruoyi.nail.aftersale.domain;

import lombok.Data;

import java.util.Date;

/** Append-only after-sale audit with idempotent operations. */
@Data
public class NailAfterSaleAction {
    private Long id;
    private String tenantId;
    private Long afterSaleId;
    private String requestId;
    private String operation;
    private String fromStatus;
    private String toStatus;
    private String note;
    private String operatorType;
    private Long operatorId;
    private Date createTime;
}
