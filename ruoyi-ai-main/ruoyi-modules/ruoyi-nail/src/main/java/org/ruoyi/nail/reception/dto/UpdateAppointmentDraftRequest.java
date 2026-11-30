package org.ruoyi.nail.reception.dto;

import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateAppointmentDraftRequest(@NotNull @PositiveOrZero Integer expectedVersion,
                                             @Positive Long customerId,
                                             @Positive Long serviceVariantId,
                                            @Positive Long technicianId,
                                            @Positive Long slotId,
                                            @Size(max = 500) String remark) {
}
