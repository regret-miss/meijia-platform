package org.ruoyi.nail.artisan.domain;

import lombok.Data;

import java.util.Date;

/** V054 nail_order_assignment: dispatch offer with acceptance deadline. */
@Data
public class NailOrderAssignment {
    private Long id;
    private String tenantId;
    private Long orderId;
    private Long artisanId;
    private Integer attempt;
    private String status;
    private String offerRequestId;
    private Date offeredTime;
    private Date deadlineTime;
    private Date respondTime;
    private String reason;
    private Long operatorId;
    private Date createTime;
    private Date updateTime;
}
