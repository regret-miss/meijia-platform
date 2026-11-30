package org.ruoyi.nail.catalog.dto;

import lombok.Builder;
import lombok.Value;

import java.util.Date;

@Value
@Builder
public class NailProductSkuVo {
    Long id;
    Long productId;
    String skuCode;
    String name;
    Integer priceCent;
    Integer stockQuantity;
    String status;
    Date createTime;
    Date updateTime;
}
