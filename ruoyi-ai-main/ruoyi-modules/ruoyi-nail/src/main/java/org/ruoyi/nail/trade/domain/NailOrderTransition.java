package org.ruoyi.nail.trade.domain;

import lombok.Data;

import java.util.Date;

/** One row per state-changing operation on an order; statuses unchanged by the operation stay null. */
@Data
public class NailOrderTransition {
    private Long id;
    private String tenantId;
    private Long orderId;
    private String requestId;
    private String requestHash;
    private String operation;
    private String orderFrom;
    private String orderTo;
    private String paymentFrom;
    private String paymentTo;
    private String fulfillmentFrom;
    private String fulfillmentTo;
    private String aftersaleFrom;
    private String aftersaleTo;
    private String reason;
    private String operatorType;
    private Long operatorId;
    private Date createTime;
}
