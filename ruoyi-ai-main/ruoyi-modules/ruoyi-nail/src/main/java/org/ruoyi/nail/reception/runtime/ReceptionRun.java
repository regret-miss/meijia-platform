package org.ruoyi.nail.reception.runtime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.ruoyi.common.tenant.core.TenantEntity;

import java.util.Date;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("nail_reception_run")
public class ReceptionRun extends TenantEntity {
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private Long conversationId;
    private Long inboundMessageId;
    private String requestId;
    private String status;
    private String route;
    private String modelCode;
    private String promptVersion;
    private Date startedTime;
    private Date finishedTime;
    private Long latencyMs;
    private Integer inputToken;
    private Integer outputToken;
    private Integer estimatedCostCent;
    private Long handoffTaskId;
    private String failureCode;
    private String failureReason;
    private String traceId;
}
