package org.ruoyi.nail.reception.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.ruoyi.common.tenant.core.TenantEntity;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("nail_reception_feedback_transition")
public class NailReceptionFeedbackTransition extends TenantEntity {
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private Long feedbackId;
    private String requestId;
    private String requestHash;
    private String action;
    private String fromStatus;
    private String toStatus;
    private Long operatorId;
    private String reason;
}
