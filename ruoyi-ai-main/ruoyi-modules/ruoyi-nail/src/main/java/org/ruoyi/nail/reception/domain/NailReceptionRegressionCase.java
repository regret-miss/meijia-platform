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
@TableName("nail_reception_regression_case")
public class NailReceptionRegressionCase extends TenantEntity {
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private Long sourceFeedbackId;
    private String caseKey;
    private String questionMasked;
    private String expectedReplyMasked;
    private String expectedRoute;
    private String knowledgeEvidenceJson;
    private String rootCause;
    private String status;
    private Long approvedBy;
    private Date approvedTime;
}
