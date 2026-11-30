package org.ruoyi.nail.touch.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CancelTouchTaskRequest {
    @NotBlank
    @Size(max = 500)
    private String reason;
}

