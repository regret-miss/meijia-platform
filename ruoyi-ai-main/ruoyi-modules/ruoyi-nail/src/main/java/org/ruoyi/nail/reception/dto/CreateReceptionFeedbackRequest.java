package org.ruoyi.nail.reception.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateReceptionFeedbackRequest(
    @NotBlank @Size(max = 4000) String correctedReply,
    @NotBlank @Size(max = 64) String reasonCategory,
    @NotBlank @Pattern(regexp = "RULE|KNOWLEDGE|RETRIEVAL|MODEL|TOOL|CONTEXT|CHANNEL") String rootCause,
    @NotBlank @Pattern(regexp = "UPDATE_RULE|UPDATE_KNOWLEDGE|ADJUST_THRESHOLD|ADD_TEST|HANDOFF|NO_CHANGE")
    String resolutionAction,
    @Size(max = 500) String note) {
}
