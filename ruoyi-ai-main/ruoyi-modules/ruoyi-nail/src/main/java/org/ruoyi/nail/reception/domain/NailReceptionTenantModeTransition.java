package org.ruoyi.nail.reception.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.ruoyi.common.tenant.core.TenantEntity;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("nail_reception_tenant_mode_transition")
public class NailReceptionTenantModeTransition extends TenantEntity {
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private String requestId;
    private String requestHash;
    private String fromMode;
    private String toMode;
    private String reason;
    private Boolean automatic;
    private Long operatorId;
}
