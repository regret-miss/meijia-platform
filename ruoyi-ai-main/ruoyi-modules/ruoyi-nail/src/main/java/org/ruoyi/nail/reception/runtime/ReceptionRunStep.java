package org.ruoyi.nail.reception.runtime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.ruoyi.common.tenant.core.TenantEntity;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("nail_reception_run_step")
public class ReceptionRunStep extends TenantEntity {
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private Long runId;
    private Integer stepNo;
    private String stepType;
    private String capability;
    private String toolName;
    private String inputSummary;
    private String outputSummary;
    private String evidenceJson;
    private String status;
    private Long latencyMs;
    private String failureCode;
}
