package org.ruoyi.nail.booking.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

import java.util.Date;

@Data
public class CreateWaitlistRequest {
    @NotNull(message = "请选择客户")
    @Positive(message = "客户ID必须为正整数")
    private Long customerId;
    @NotNull(message = "请选择服务价目")
    @Positive(message = "服务价目ID必须为正整数")
    private Long serviceVariantId;
    @NotNull(message = "请选择期望开始时间")
    @Future(message = "期望开始时间必须晚于当前时间")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date preferredStartTime;
    @NotNull(message = "请选择期望结束时间")
    @Future(message = "期望结束时间必须晚于当前时间")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date preferredEndTime;
    @Future(message = "候补过期时间必须晚于当前时间")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date expireTime;
}
