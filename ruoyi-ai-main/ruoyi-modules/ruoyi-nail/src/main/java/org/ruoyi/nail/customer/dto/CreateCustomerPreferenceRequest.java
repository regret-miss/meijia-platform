package org.ruoyi.nail.customer.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateCustomerPreferenceRequest(
    @NotBlank
    @Pattern(regexp = "[A-Z][A-Z0-9_]{1,63}", message = "偏好类型格式不正确")
    String preferenceKey,
    @NotBlank @Size(max = 500) String preferenceValue,
    @NotBlank @Size(max = 32) String sourceType,
    @Size(max = 32) String sourceChannel,
    @Size(max = 128) String sourceReference) {
}
