package org.ruoyi.nail.culture.domain;

import lombok.Data;
import java.time.LocalDateTime;

@Data
public class CultureLicense {
    private Long id;
    private String tenantId;
    private Long ipId;
    private Integer versionNumber;
    private String contractReference;
    private String evidenceSha256;
    private LocalDateTime validFrom;
    private LocalDateTime validUntil;
    private Boolean allowSale;
    private Boolean allowAiAdaptation;
    private Boolean allowTraining;
    private Boolean allowCrossBorder;
    private String attributionRule;
    private Integer royaltyBasisPoints;
    private String termsHash;
    private String status;
    private Long registeredBy;
}
