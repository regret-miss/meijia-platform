package org.ruoyi.nail.reception.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.Date;

public record KnowledgeStateRequest(@NotBlank @Size(max = 500) String reason, Date expiresTime) {
}
