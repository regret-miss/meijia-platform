package org.ruoyi.nail.reception.dto;

import jakarta.validation.constraints.NotNull;

public record AssignHandoffRequest(@NotNull Long assigneeId) {
}

