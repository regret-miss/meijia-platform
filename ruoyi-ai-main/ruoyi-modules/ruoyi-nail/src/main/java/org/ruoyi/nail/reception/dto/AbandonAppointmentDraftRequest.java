package org.ruoyi.nail.reception.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record AbandonAppointmentDraftRequest(@NotNull @Positive Integer expectedVersion,
                                              @NotBlank @Size(max = 500) String reason) {
}
