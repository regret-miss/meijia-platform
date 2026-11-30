package org.ruoyi.nail.fulfillment.domain;

import lombok.Data;

import java.util.Date;

/** V056 nail_production_progress: key-node progress records with photo evidence. */
@Data
public class NailProductionProgress {
    private Long id;
    private String tenantId;
    private Long taskId;
    private String node;
    private String images;
    private String note;
    private Long operatorId;
    private Date createTime;
}
