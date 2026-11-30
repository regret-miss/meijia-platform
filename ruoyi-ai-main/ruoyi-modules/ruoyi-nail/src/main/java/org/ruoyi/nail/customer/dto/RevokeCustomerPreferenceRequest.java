package org.ruoyi.nail.customer.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RevokeCustomerPreferenceRequest(
    @NotBlank @Size(max = 500) String reason) {
}
