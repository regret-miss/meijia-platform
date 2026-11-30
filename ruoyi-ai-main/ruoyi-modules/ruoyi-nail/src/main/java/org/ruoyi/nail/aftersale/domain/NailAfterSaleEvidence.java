package org.ruoyi.nail.aftersale.domain;

import lombok.Data;

import java.util.Date;

/** Evidence files resolved through short-lived signed URLs only; the key is stored, never a URL. */
@Data
public class NailAfterSaleEvidence {
    private Long id;
    private String tenantId;
    private Long afterSaleId;
    private String fileKey;
    private String mediaType;
    private Long uploadedBy;
    private String uploadedByType;
    private Date createTime;
}
