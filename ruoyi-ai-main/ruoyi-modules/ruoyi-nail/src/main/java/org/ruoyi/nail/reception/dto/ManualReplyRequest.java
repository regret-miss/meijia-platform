package org.ruoyi.nail.reception.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.NotNull;

public record ManualReplyRequest(@NotNull Long inboundMessageId,
                                 @NotBlank @Size(max = 4000) String content) {
}
