package org.ruoyi.nail.booking.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import lombok.Data;

import java.util.Date;

@Data
public class AppointmentQuery {
    @Positive(message = "客户ID必须为正整数")
    private Long customerId;
    @Positive(message = "技师ID必须为正整数")
    private Long technicianId;
    @Pattern(regexp = "PENDING_CONFIRM|BOOKED|CHECKED_IN|CANCELLED|NO_SHOW", message = "预约状态不正确")
    private String status;
    private Date from;
    private Date to;
}
