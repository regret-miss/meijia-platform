package org.ruoyi.nail.culture.domain;

import lombok.Data;

@Data
public class CultureIp {
    private Long id;
    private String tenantId;
    private String name;
    private String rightsHolder;
    private String description;
}
