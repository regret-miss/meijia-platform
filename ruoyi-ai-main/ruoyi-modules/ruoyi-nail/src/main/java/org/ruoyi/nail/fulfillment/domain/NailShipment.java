package org.ruoyi.nail.fulfillment.domain;

import lombok.Data;

import java.util.Date;

/** V056 nail_shipment: one shipment per order; tracking number set at dispatch only. */
@Data
public class NailShipment {
    private Long id;
    private String tenantId;
    private Long orderId;
    private String carrierCode;
    private String trackingNo;
    private String status;
    private String shipRequestId;
    private Date shippedTime;
    private Date deliveredTime;
    private Date autoConfirmDeadline;
    private Long operatorId;
    private Date createTime;
    private Date updateTime;
}
