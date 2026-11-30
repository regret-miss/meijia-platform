package org.ruoyi.nail.trade.domain;

import lombok.Data;

import java.util.Date;

@Data
public class NailQuote {
    private Long id;
    private String tenantId;
    private Long consumerId;
    private String items;
    private Long itemAmount;
    private Long feeAmount;
    private Long shippingAmount;
    private Long totalAmount;
    private String currency;
    private String quoteHash;
    private String status;
    private Date expiresAt;
    private Integer version;
    private Date createTime;
    private Date updateTime;
}
