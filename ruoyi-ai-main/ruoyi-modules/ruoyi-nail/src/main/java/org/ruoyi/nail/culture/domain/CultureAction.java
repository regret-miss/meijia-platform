package org.ruoyi.nail.culture.domain;

import lombok.Data;

@Data
public class CultureAction {
    private Long id;
    private String operation;
    private String payloadHash;
    private Long resourceId;
}
