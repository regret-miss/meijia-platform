package org.ruoyi.nail.fulfillment.domain;

import lombok.Data;

import java.util.Date;

/** V056 nail_logistics_event: append-only provider events; replays dedupe on event_hash. */
@Data
public class NailLogisticsEvent {
    private Long id;
    private String tenantId;
    private Long shipmentId;
    private Date eventTime;
    private String status;
    private String description;
    private String eventHash;
    private Date createTime;
}
