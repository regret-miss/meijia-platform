package org.ruoyi.nail.booking.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

import java.util.Date;

@Data
public class CreateScheduleSlotRequest {
    @NotNull(message = "请选择技师")
    @Positive(message = "技师ID必须为正整数")
    private Long technicianId;
    @NotNull(message = "请选择开始时间")
    @Future(message = "开始时间必须晚于当前时间")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date startTime;
    @NotNull(message = "请选择结束时间")
    @Future(message = "结束时间必须晚于当前时间")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date endTime;
    @NotNull(message = "请输入可预约容量")
    @Min(value = 1, message = "可预约容量不能小于1")
    @Max(value = 3, message = "单个时段最多同时接待3人")
    private Integer capacity;
}
