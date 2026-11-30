package org.ruoyi.nail.reception.dto;

import lombok.Data;

@Data
public class KnowledgeEntryQuery {
    private String title;
    private String entryType;
    private String status;
    private String vectorStatus;
}

