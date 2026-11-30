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
@TableName("nail_style_asset")
public class NailStyleAsset extends TenantEntity {
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private String name;
    private String sourceType;
    private String objectKey;
    private String thumbnailObjectKey;
    private String sha256;
    private String mimeType;
    private Long fileSize;
    private Integer width;
    private Integer height;
    private String category;
    private String style;
    private String colorFamily;
    private String nailShape;
    private String craft;
    private String tagsJson;
    private String copyrightStatus;
    private Boolean aiUsable;
    private String sourceCreationTaskId;
    private Long sourceCreationResultId;
    private String status;
    @TableLogic
    private String delFlag;
}
