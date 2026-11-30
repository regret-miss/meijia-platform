package org.ruoyi.nail.ordermessage.domain;

import lombok.Data;

import java.util.Date;

/** One conversation per order; participants are consumer, assigned artisan and operators. */
@Data
public class NailOrderConversation {
    private Long id;
    private String tenantId;
    private Long orderId;
    private Long consumerId;
    /** Assigned artisan (user id), filled at dispatch; null until an assignment is ACCEPTED. */
    private Long artisanId;
    private String status;
    private String closeReason;
    private Date createTime;
    private Date updateTime;
}
