package org.ruoyi.nail.customer.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record MergeContactIdentityRequest(
    @NotNull @Positive Long customerId,
    @NotBlank @Size(max = 500) String reason) {
}
