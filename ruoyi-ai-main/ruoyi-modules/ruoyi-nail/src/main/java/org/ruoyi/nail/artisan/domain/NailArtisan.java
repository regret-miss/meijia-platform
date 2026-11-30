package org.ruoyi.nail.artisan.domain;

import lombok.Data;

import java.util.Date;

/** V054 nail_artisan: certified artisan bound to a restricted admin account. */
@Data
public class NailArtisan {
    private Long id;
    private String tenantId;
    private Long userId;
    private String displayName;
    private String phoneCipher;
    private String status;
    private String createRequestId;
    private Date createTime;
    private Date updateTime;
}
