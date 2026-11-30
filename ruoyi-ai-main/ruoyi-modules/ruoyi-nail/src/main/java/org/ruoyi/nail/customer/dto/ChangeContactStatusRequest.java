package org.ruoyi.nail.customer.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ChangeContactStatusRequest(
    @NotBlank @Size(max = 24) String status,
    @NotBlank @Size(max = 500) String reason) {
}
