package org.ruoyi.nail.culture.domain;

import lombok.Data;

@Data
public class CultureStoryCard {
    private Long id;
    private String tenantId;
    private String title;
    private String body;
    private String sourceReference;
    private String attribution;
}
