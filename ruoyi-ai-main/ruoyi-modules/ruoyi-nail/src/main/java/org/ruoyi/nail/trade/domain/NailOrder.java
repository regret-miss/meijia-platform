package org.ruoyi.nail.trade.domain;

import lombok.Data;

import java.util.Date;

@Data
public class NailOrder {
    private Long id;
    private String tenantId;
    private Long consumerId;
    private String orderNo;
    private String shortNo;
    private String orderStatus;
    private String paymentStatus;
    private String fulfillmentStatus;
    private String afterSaleStatus;
    private Long quoteId;
    private Long designVersionId;
    private Long handProfileVersionId;
    private Long itemAmount;
    private Long feeAmount;
    private Long shippingAmount;
    private Long totalAmount;
    private String currency;
    private String designSnapshot;
    private String sizeSnapshot;
    private String priceSnapshot;
    private String addressSnapshot;
    private String cancelReason;
    private Date completeTime;
    /** 承诺发货时间：支付成功时按当期履约 SLA 快照写入，或管理端人工覆盖；null = 无承诺。 */
    private Date promisedShipTime;
    /** SLA = 自动快照；MANUAL = 管理端人工覆盖（原因记在订单操作审计里）。 */
    private String promisedShipSource;
    private Integer version;
    private String createRequestId;
    private Date createTime;
    private Date updateTime;
}
