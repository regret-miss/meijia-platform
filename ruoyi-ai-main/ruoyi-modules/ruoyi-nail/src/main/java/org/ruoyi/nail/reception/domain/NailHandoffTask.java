package org.ruoyi.nail.reception.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.ruoyi.common.tenant.core.TenantEntity;

import java.util.Date;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("nail_handoff_task")
public class NailHandoffTask extends TenantEntity {
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private Long conversationId;
    private Long customerId;
    private Long sourceMessageId;
    private String requestId;
    private String requestHash;
    private String triggerType;
    private String reason;
    private String summaryJson;
    private String recentMessagesJson;
    private String toolsJson;
    private String status;
    private Long assigneeId;
    private Date firstResponseDeadline;
    private Date assignedTime;
    private Integer escalationLevel;
    private Date escalatedTime;
    private Long resolvedBy;
    private Date resolvedTime;
    private String resolutionNote;
    private String closeReason;
}
