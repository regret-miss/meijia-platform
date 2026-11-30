package org.ruoyi.nail.catalog.dto;

import lombok.Builder;
import lombok.Value;

import java.util.Date;
import java.util.List;

@Value
@Builder
public class NailServiceVo {
    Long id;
    String serviceCode;
    String name;
    String description;
    String status;
    Integer sort;
    Date createTime;
    Date updateTime;
    List<NailServiceVariantVo> variants;
}
