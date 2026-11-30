package org.ruoyi.nail.reception.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.ruoyi.common.tenant.core.TenantEntity;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("nail_conversation_transition")
public class NailConversationTransition extends TenantEntity {
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private Long conversationId;
    private Long handoffTaskId;
    private String requestId;
    private String requestHash;
    private String action;
    private String fromStatus;
    private String toStatus;
    private Long operatorId;
    private String reason;
}
