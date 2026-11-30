package org.ruoyi.nail.creation.dto;

import lombok.Builder;
import lombok.Value;

import java.util.Date;
import java.util.List;

@Value
@Builder
public class CreationTaskVo {
    Long id;
    String requestId;
    String title;
    String taskType;
    String status;
    String prompt;
    String aspectRatio;
    String resolution;
    Integer outputCount;
    Long seed;
    String creativeMode;
    String nailShape;
    String finish;
    String designStyle;
    String layoutStyle;
    String trendPreset;
    String referenceStrategy;
    String colorPalette;
    Long operatorId;
    Date startedTime;
    Date finishedTime;
    String errorCode;
    String errorMessage;
    Integer retryCount;
    Date createTime;
    Date updateTime;
    List<CreationResultVo> results;
}
