package org.ruoyi.nail.fulfillment.domain;

import lombok.Data;

import java.util.Date;

/** V056 nail_production_task: production per accepted assignment; rework rounds never overwrite history. */
@Data
public class NailProductionTask {
    private Long id;
    private String tenantId;
    private Long orderId;
    private Long assignmentId;
    private Long artisanId;
    private Integer round;
    private String status;
    private Date startedTime;
    private Date readyTime;
    private Date createTime;
    private Date updateTime;
}
