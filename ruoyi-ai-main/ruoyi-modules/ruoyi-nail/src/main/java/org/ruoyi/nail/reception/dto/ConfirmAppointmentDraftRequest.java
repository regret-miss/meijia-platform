package org.ruoyi.nail.reception.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ConfirmAppointmentDraftRequest(@NotBlank @Size(min = 64, max = 64) String confirmationToken) {
}
