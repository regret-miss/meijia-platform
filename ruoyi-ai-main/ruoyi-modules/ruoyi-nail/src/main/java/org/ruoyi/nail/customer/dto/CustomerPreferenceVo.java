package org.ruoyi.nail.customer.dto;

import lombok.Builder;
import lombok.Value;

import java.util.Date;

@Value
@Builder
public class CustomerPreferenceVo {
    Long id;
    Long customerId;
    String preferenceKey;
    String preferenceValue;
    String sourceType;
    String sourceChannel;
    String sourceReference;
    String status;
    Long confirmedBy;
    Date confirmedTime;
    Long revokedBy;
    Date revokedTime;
    String revokeReason;
    Date createTime;
    Date updateTime;
}
