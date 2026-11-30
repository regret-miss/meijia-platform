package org.ruoyi.nail.booking.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CreateAppointmentRequest {
    @NotNull(message = "请选择客户")
    @Positive(message = "客户ID必须为正整数")
    private Long customerId;
    @NotNull(message = "请选择技师")
    @Positive(message = "技师ID必须为正整数")
    private Long technicianId;
    @NotNull(message = "请选择预约时段")
    @Positive(message = "时段ID必须为正整数")
    private Long slotId;
    @NotNull(message = "请选择服务价目")
    @Positive(message = "服务价目ID必须为正整数")
    private Long serviceVariantId;
    @Size(max = 500, message = "预约备注不能超过500个字符")
    private String remark = "";
}
