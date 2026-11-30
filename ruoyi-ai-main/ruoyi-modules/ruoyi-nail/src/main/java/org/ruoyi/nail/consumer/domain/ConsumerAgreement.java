package org.ruoyi.nail.consumer.domain;

import lombok.Data;
import java.time.LocalDateTime;

@Data
public class ConsumerAgreement {
    private Long id;
    private AgreementType agreementType;
    private String version;
    private String title;
    private String content;
    private String contentHash;
    private LocalDateTime effectiveFrom;
    private Long publishedBy;
}
