package org.ruoyi.nail.booking.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CheckinAppointmentRequest {
    @NotNull(message = "请输入实收金额")
    @Min(value = 0, message = "实收金额不能小于0")
    @Max(value = 100000000, message = "实收金额超出允许范围")
    private Integer amountCent;
    @Min(value = 1, message = "补甲周期不能少于1天")
    @Max(value = 365, message = "补甲周期不能超过365天")
    private Integer refillCycleDays;
    @Size(max = 500, message = "核销备注不能超过500个字符")
    private String remark = "";
}
