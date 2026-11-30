package org.ruoyi.nail.customer.dto;

import lombok.Builder;
import lombok.Value;

import java.util.Date;

@Value
@Builder
public class ContactVo {
    Long id;
    String channelCode;
    String externalUserId;
    String unionId;
    String nickname;
    String avatarUrl;
    String phoneMasked;
    String status;
    Long customerId;
    String customerName;
    String bindingStatus;
    Date createTime;
    Date updateTime;
}
