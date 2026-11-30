package org.ruoyi.nail.culture.domain;

import lombok.Data;

@Data
public class CultureElementVersion {
    private Long id;
    private String tenantId;
    private Long elementId;
    private Integer versionNumber;
    private String name;
    private String description;
    private String craftNotes;
    private Long licenseId;
    private Long assetId;
    private Long evidenceAssetId;
    private String regionCode;
    private String channelCode;
    private String contentHash;
    private String status;
    private Integer lockVersion;
    private Long createdBy;
    private Long reviewedBy;
    private String reviewReason;
    private java.time.LocalDateTime publishedTime;
}
