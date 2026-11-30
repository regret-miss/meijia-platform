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
@TableName("nail_product")
public class NailProduct extends TenantEntity {
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private String productCode;
    private String name;
    private String productType;
    private String description;
    private Long coverAssetId;
    private String status;
    private Integer sort;
    @TableLogic
    private String delFlag;
}
