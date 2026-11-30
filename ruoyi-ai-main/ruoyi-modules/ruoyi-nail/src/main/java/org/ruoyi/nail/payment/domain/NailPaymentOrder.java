package org.ruoyi.nail.payment.domain;

import lombok.Data;

import java.util.Date;

/** One active payment attempt per trade order; replays return the same row. */
@Data
public class NailPaymentOrder {
    private Long id;
    private String tenantId;
    private Long orderId;
    private Long consumerId;
    private Long amount;
    private String currency;
    private String provider;
    private String prepayToken;
    private String status;
    private String payRequestId;
    private Date expireTime;
    private Date paidTime;
    private Integer version;
    private Date createTime;
    private Date updateTime;
}
