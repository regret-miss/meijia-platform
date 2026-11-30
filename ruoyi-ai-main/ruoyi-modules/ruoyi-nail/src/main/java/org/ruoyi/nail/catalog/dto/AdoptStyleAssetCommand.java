package org.ruoyi.nail.catalog.dto;

import java.util.List;

public record AdoptStyleAssetCommand(
    String tenantId,
    Long sourceTaskId,
    Long sourceResultId,
    String requestId,
    String requestHash,
    String name,
    String category,
    String style,
    String colorFamily,
    String nailShape,
    String craft,
    List<String> tags,
    String copyrightStatus,
    Boolean aiUsable,
    String status
) {
}

