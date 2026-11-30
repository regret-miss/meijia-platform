package org.ruoyi.nail.fulfillment.domain;

import lombok.Data;

import java.util.Date;

/** V056 nail_quality_inspection: inspection rounds; failing rounds are preserved and force REWORK. */
@Data
public class NailQualityInspection {
    private Long id;
    private String tenantId;
    private Long orderId;
    private Long taskId;
    private Integer round;
    private String templateVersion;
    private String result;
    private Long inspectorId;
    private String requestId;
    private String failReasons;
    private Date createTime;
}
