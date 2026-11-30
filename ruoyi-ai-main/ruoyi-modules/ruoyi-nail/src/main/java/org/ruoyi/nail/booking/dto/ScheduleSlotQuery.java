package org.ruoyi.nail.booking.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

import java.util.Date;

@Data
public class ScheduleSlotQuery {
    @Positive(message = "技师ID必须为正整数")
    private Long technicianId;
    @NotNull(message = "请选择查询开始时间")
    private Date from;
    @NotNull(message = "请选择查询结束时间")
    private Date to;
}
