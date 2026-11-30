package org.ruoyi.nail.artisan.domain;

import lombok.Data;

import java.util.Date;

/** V054 nail_artisan_capacity: daily slots; accepted assignment consumes one slot. */
@Data
public class NailArtisanCapacity {
    private Long id;
    private String tenantId;
    private Long artisanId;
    private Date workDate;
    private Integer capacity;
    private Integer used;
    private Integer version;
    private Date createTime;
    private Date updateTime;
}
