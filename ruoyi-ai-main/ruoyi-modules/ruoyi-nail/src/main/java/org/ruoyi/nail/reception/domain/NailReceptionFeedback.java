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
@TableName("nail_reception_feedback")
public class NailReceptionFeedback extends TenantEntity {
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private String requestId;
    private String requestHash;
    private Long runId;
    private Long inboundMessageId;
    private Long outboundMessageId;
    private String questionMasked;
    private String originalReplyMasked;
    private String correctedReplyMasked;
    private String reasonCategory;
    private String rootCause;
    private String resolutionAction;
    private String route;
    private String policyResult;
    private String knowledgeEvidenceJson;
    private String status;
    private String resolutionNote;
    private Long regressionCaseId;
    private Long operatorId;
    private Long reviewedBy;
    private Date reviewedTime;
    private Date expiresTime;
}
