package org.ruoyi.nail.touch.dto;

import jakarta.validation.constraints.AssertTrue;
import lombok.Data;

import java.util.Date;

@Data
public class TouchTaskQuery {
    private Long customerId;
    private String taskType;
    private String status;
    private Date scheduledFrom;
    private Date scheduledTo;

    @AssertTrue(message = "触达任务查询结束时间必须晚于开始时间")
    public boolean isRangeValid() {
        return scheduledFrom == null || scheduledTo == null || scheduledFrom.before(scheduledTo);
    }
}

