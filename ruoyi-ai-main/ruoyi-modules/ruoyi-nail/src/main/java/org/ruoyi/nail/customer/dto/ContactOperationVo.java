package org.ruoyi.nail.customer.dto;

import lombok.Builder;
import lombok.Value;

import java.util.Date;

@Value
@Builder
public class ContactOperationVo {
    Long id;
    String operation;
    Long channelUserId;
    String fromStatus;
    String toStatus;
    Long sourceCustomerId;
    Long targetCustomerId;
    String reason;
    Long operatorId;
    Long rollbackOfId;
    Long rolledBackById;
    Date createTime;
}
