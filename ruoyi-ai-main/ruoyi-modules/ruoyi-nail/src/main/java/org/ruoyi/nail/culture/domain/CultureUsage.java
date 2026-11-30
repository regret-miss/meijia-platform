package org.ruoyi.nail.culture.domain;

import lombok.Data;
import java.time.LocalDateTime;

@Data
public class CultureUsage {
    private Long id;
    private String tenantId;
    private Long licenseId;
    private Long ipId;
    private String subjectType;
    private Long subjectId;
    private String usagePurpose;
    private String regionCode;
    private String channelCode;
    private String termsHash;
    private LocalDateTime usedAt;
}
