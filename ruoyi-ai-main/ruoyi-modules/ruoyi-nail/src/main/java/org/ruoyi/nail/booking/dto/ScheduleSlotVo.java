package org.ruoyi.nail.booking.dto;

import lombok.Builder;
import lombok.Value;

import java.util.Date;

@Value
@Builder
public class ScheduleSlotVo {
    Long id;
    Long technicianId;
    Date startTime;
    Date endTime;
    Integer capacity;
    Integer bookedCount;
    Integer remainingCapacity;
    String status;
}
