package org.ruoyi.nail.reception.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ResolveHandoffRequest(@NotBlank @Size(max = 500) String note) {
}

