package org.ruoyi.nail.creation.dto;

import lombok.Builder;
import lombok.Value;

import java.math.BigDecimal;
import java.util.Date;

@Value
@Builder
public class CreationResultVo {
    Long id;
    String previewUrl;
    String mimeType;
    Long fileSize;
    Integer width;
    Integer height;
    BigDecimal score;
    String reviewStatus;
    String reviewNote;
    Long reviewerId;
    Date reviewTime;
    Long adoptedStyleAssetId;
    Integer sort;
    Date createTime;
}
