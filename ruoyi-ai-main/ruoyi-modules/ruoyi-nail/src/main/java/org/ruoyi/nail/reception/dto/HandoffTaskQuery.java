package org.ruoyi.nail.reception.dto;

import lombok.Data;

@Data
public class HandoffTaskQuery {
    private String status;
    private String triggerType;
    private Long assigneeId;
}

