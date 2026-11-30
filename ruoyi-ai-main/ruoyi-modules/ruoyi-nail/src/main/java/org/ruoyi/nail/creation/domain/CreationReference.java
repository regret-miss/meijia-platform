package org.ruoyi.nail.creation.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.ruoyi.common.tenant.core.TenantEntity;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("nail_creation_reference")
public class CreationReference extends TenantEntity {

    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private Long taskId;
    private String referenceType;
    private Long assetId;
    private String objectKeySnapshot;
    private String copyrightStatusSnapshot;
    private Integer sort;
}
