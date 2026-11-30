package org.ruoyi.nail.touch.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.ruoyi.common.tenant.core.TenantEntity;

import java.util.Date;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("nail_touch_task")
public class NailTouchTask extends TenantEntity {
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private String idempotencyKey;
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
    private String payloadJson;
    private String cancelReason;
}

