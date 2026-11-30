package org.ruoyi.nail.culture.domain;

import lombok.Data;

@Data
public class CultureAsset {
    private Long id;
    private String tenantId;
    private Long ipId;
    private String assetKind;
    private String originalKey;
    private String derivativeKey;
    private String contentSha256;
    private Integer byteSize;
    private String mimeType;
    private String status;
    private Long uploadedBy;
    private Long reviewedBy;
    private String reviewReason;
}
