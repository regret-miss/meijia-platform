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
@TableName("nail_knowledge_governance_transition")
public class NailKnowledgeGovernanceTransition extends TenantEntity {
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private String resourceType;
    private Long resourceId;
    private String requestId;
    private String requestHash;
    private String action;
    private String fromStatus;
    private String toStatus;
    private Integer resourceVersion;
    private Long operatorId;
    private Long reviewerId;
    private Date expiresTime;
    private String reason;
}
