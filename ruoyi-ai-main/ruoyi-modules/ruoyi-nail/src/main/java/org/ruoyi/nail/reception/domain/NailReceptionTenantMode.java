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
@TableName("nail_reception_tenant_mode")
public class NailReceptionTenantMode extends TenantEntity {
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private String mode;
    private String reason;
    private Boolean automatic;
    private Integer consecutiveModelFailures;
    private Date failureWindowStart;
    private Integer consecutiveQualityFailures;
    private Date qualityWindowStart;
    /** 接管首响超时的升级对象（租户维度）；NULL 表示回退到全局配置。 */
    private Long escalationAssigneeId;
    private Date triggeredTime;
    private Date recoveredTime;
    private Integer version;
}
