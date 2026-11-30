package org.ruoyi.nail.creation.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class RejectCreationResultRequest {
    @NotBlank(message = "请输入拒绝原因")
    @Size(max = 500, message = "拒绝原因不能超过500个字符")
    private String reason;
}

