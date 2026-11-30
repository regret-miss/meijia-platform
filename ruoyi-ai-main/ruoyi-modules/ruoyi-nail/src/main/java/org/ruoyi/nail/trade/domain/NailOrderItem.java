package org.ruoyi.nail.trade.domain;

import lombok.Data;

import java.util.Date;

@Data
public class NailOrderItem {
    private Long id;
    private String tenantId;
    private Long orderId;
    private Long skuId;
    private Long productId;
    private String name;
    private Long unitAmount;
    private Integer quantity;
    private Long amount;
    private Date createTime;
}
