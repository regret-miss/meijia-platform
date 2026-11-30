package org.ruoyi.nail.reception.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record KnowledgeDeleteRequest(@NotBlank @Size(max = 500) String reason) {
}
