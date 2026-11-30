package org.ruoyi.nail.artisan.domain;

import lombok.Data;

import java.util.Date;

/** V054 nail_artisan_skill: craft skills used to filter assignment candidates. */
@Data
public class NailArtisanSkill {
    private Long id;
    private String tenantId;
    private Long artisanId;
    private String craftCode;
    private String level;
    private Date createTime;
}
