package org.ruoyi.nail.catalog.dto;

import lombok.Builder;
import lombok.Value;

import java.util.Date;
import java.util.List;

@Value
@Builder
public class NailProductVo {
    Long id;
    String productCode;
    String name;
    String productType;
    String description;
    Long coverAssetId;
    String coverName;
    String coverThumbnailUrl;
    String status;
    Integer sort;
    Integer skuCount;
    Integer activeSkuCount;
    Integer minPriceCent;
    Integer maxPriceCent;
    Long totalStockQuantity;
    Date createTime;
    Date updateTime;
    List<NailProductSkuVo> skus;
}
