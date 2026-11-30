package org.ruoyi.nail.reception.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record DataSubjectRequest(@NotBlank @Size(max = 500) String reason) {
}
