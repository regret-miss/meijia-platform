package org.ruoyi.nail.fulfillment.domain;

import lombok.Data;

/** V056 nail_quality_item: checklist item results per inspection. */
@Data
public class NailQualityItem {
    private Long id;
    private String tenantId;
    private Long inspectionId;
    private String itemCode;
    private String result;
    private String note;
}
