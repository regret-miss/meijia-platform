package org.ruoyi.nail.artisan.domain;

import lombok.Data;

import java.util.Date;

/** V054 nail_assignment_event: append-only assignment audit. */
@Data
public class NailAssignmentEvent {
    private Long id;
    private String tenantId;
    private Long assignmentId;
    private String operation;
    private String fromStatus;
    private String toStatus;
    private String requestId;
    private String reason;
    private String operatorType;
    private Long operatorId;
    private Date createTime;
}
