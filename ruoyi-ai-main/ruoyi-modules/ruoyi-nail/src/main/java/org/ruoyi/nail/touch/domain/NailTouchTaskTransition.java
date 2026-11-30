package org.ruoyi.nail.touch.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

@Data
@TableName("nail_touch_task_transition")
public class NailTouchTaskTransition {
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private String tenantId;
    private Long taskId;
    private String requestId;
    private String requestHash;
    private String operation;
    private String fromStatus;
    private String toStatus;
    private String reason;
    private Long operatorId;
    private Date createTime;
}

