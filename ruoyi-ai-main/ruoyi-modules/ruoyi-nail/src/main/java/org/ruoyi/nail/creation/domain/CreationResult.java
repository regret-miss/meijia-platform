package org.ruoyi.nail.creation.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.ruoyi.common.tenant.core.TenantEntity;

import java.math.BigDecimal;
import java.util.Date;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("nail_creation_result")
public class CreationResult extends TenantEntity {

    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private Long taskId;
    private String objectKey;
    private String thumbnailObjectKey;
    private String sha256;
    private String mimeType;
    private Long fileSize;
    private Integer width;
    private Integer height;
    private BigDecimal score;
    private String reviewStatus;
    private String reviewNote;
    private Long reviewerId;
    private Date reviewTime;
    private String reviewRequestId;
    private String reviewRequestHash;
    private Long adoptedStyleAssetId;
    private Integer sort;
    @TableLogic
    private String delFlag;
}
