package org.ruoyi.nail.catalog.dto;

import lombok.Builder;
import lombok.Value;

import java.util.Date;
import java.util.List;

@Value
@Builder
public class NailServiceVariantVo {
    Long id;
    Long serviceId;
    String name;
    Integer priceCent;
    Integer durationMinute;
    List<Long> technicianIds;
    String status;
    Integer sort;
    Date createTime;
    Date updateTime;
}
