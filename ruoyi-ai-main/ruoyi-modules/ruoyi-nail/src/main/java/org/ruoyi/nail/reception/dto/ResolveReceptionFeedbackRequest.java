package org.ruoyi.nail.reception.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ResolveReceptionFeedbackRequest(
    @NotBlank @Pattern(regexp = "UPDATE_RULE|UPDATE_KNOWLEDGE|ADJUST_THRESHOLD|ADD_TEST|HANDOFF|NO_CHANGE")
    String resolutionAction,
    @NotBlank @Size(max = 500) String resolutionNote) {
}
