package org.ruoyi.nail.reception.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record PromoteRegressionCaseRequest(
    @NotBlank @Pattern(regexp = "PRICE_QUERY|STORE_INFO|SCHEDULE_QUERY|OPEN_QUESTION|HANDOFF|UNKNOWN")
    String expectedRoute) {
}
