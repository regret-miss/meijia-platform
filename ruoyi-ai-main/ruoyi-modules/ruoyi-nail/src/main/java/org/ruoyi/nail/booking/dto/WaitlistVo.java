package org.ruoyi.nail.booking.dto;

import lombok.Builder;
import lombok.Value;

import java.util.Date;

@Value
@Builder
public class WaitlistVo {
    Long id;
    Long customerId;
    Long serviceVariantId;
    Date preferredStartTime;
    Date preferredEndTime;
    String status;
    Date expireTime;
    Date createTime;
}
