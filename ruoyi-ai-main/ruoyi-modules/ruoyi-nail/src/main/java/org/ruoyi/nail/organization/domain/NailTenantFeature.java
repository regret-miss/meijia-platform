package org.ruoyi.nail.organization.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.ruoyi.common.tenant.core.TenantEntity;

import java.util.Date;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("nail_tenant_feature")
public class NailTenantFeature extends TenantEntity {

    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private String featureCode;
    private Boolean enabled;
    private Date effectiveFrom;
    private Date effectiveTo;
    private String remark;
}
