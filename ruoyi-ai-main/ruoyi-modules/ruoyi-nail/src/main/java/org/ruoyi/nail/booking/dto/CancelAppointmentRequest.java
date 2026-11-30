package org.ruoyi.nail.booking.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CancelAppointmentRequest {
    @NotBlank(message = "请输入取消原因")
    @Size(max = 500, message = "取消原因不能超过500个字符")
    private String reason;
}
