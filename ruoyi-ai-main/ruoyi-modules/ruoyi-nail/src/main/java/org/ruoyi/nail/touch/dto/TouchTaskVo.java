package org.ruoyi.nail.touch.dto;

import lombok.Builder;
import lombok.Data;

import java.util.Date;

@Data
@Builder
public class TouchTaskVo {
    private Long id;
    private Long customerId;
    private String channelCode;
    private String taskType;
    private Date scheduledTime;
    private String status;
    private Integer attemptCount;
    private Integer maxAttempts;
    private Date nextAttemptTime;
    private Date deliveredTime;
    private String failureReason;
    private String cancelReason;
    private Date createTime;
    private Date updateTime;
}

