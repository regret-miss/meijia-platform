package org.ruoyi.nail.creation.dto;

import lombok.Data;

@Data
public class CreationTaskQuery {
    private String status;
    private String taskType;
    private Long operatorId;
    private String title;
}
