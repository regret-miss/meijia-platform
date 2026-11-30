package org.ruoyi.nail.catalog.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.ruoyi.common.tenant.core.TenantEntity;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("nail_service_variant")
public class NailServiceVariant extends TenantEntity {
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private Long serviceId;
    private String name;
    private Integer priceCent;
    private Integer durationMinute;
    private String technicianIdsJson;
    private String status;
    private Integer sort;
    @TableLogic
    private String delFlag;
}
