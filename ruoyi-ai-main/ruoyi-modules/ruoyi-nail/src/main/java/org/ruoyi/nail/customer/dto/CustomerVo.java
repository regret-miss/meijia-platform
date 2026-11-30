package org.ruoyi.nail.customer.dto;

import lombok.Builder;
import lombok.Value;

import java.util.Date;

@Value
@Builder
public class CustomerVo {
    Long id;
    String name;
    String phoneMasked;
    Integer visitCount;
    Long consumeTotalCent;
    Date lastVisitTime;
    Date nextRefillDate;
    Boolean dormantFlag;
    String status;
    Date createTime;
    Date updateTime;
}
