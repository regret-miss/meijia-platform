package org.ruoyi.nail.aftersale.domain;

import lombok.Data;

import java.util.Date;

/** After-sale case; rules version frozen at application, refund executes through the payment domain. */
@Data
public class NailAfterSale {
    private Long id;
    private String tenantId;
    private Long orderId;
    private Long consumerId;
    private String type;
    private String status;
    private String reason;
    private Long expectedAmount;
    private String rulesVersion;
    private String applyRequestId;
    private Date resolvedTime;
    private Date createTime;
    private Date updateTime;
}
