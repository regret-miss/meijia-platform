package org.ruoyi.nail.creation.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.ruoyi.common.tenant.core.TenantEntity;

import java.util.Date;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("nail_creation_task")
public class CreationTask extends TenantEntity {

    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private String requestId;
    private String requestHash;
    private String title;
    private String taskType;
    private String status;
    private String providerCode;
    private String modelCode;
    private String promptRaw;
    private String promptCompiled;
    private String promptTemplateVersion;
    private String aspectRatio;
    private String resolution;
    private Integer outputCount;
    private Long seed;
    private String creativeMode;
    private String nailShape;
    private String finish;
    private String designStyle;
    private String layoutStyle;
    private String trendPreset;
    private String referenceStrategy;
    private String colorPalette;
    private Long operatorId;
    private Date startedTime;
    private Date finishedTime;
    private String errorCode;
    private String errorMessage;
    private Integer tokenUsage;
    private Integer estimatedCostCent;
    private Integer retryCount;
    @TableLogic
    private String delFlag;
}
