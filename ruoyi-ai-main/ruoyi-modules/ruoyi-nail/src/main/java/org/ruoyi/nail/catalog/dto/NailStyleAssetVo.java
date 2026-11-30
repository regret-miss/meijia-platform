package org.ruoyi.nail.catalog.dto;

import lombok.Builder;
import lombok.Value;

import java.util.Date;
import java.util.List;

@Value
@Builder
public class NailStyleAssetVo {
    Long id;
    String name;
    String sourceType;
    String previewUrl;
    String thumbnailUrl;
    String sha256;
    String mimeType;
    Long fileSize;
    Integer width;
    Integer height;
    String category;
    String style;
    String colorFamily;
    String nailShape;
    String craft;
    List<String> tags;
    String copyrightStatus;
    Boolean aiUsable;
    String status;
    Date createTime;
    Date updateTime;
}
