package org.ruoyi.nail.booking.dto;

import lombok.Builder;
import lombok.Value;

import java.util.Date;

@Value
@Builder
public class AppointmentVo {
    Long id;
    Long customerId;
    Long technicianId;
    Long slotId;
    Long serviceVariantId;
    String status;
    Date appointmentTime;
    String remark;
    String cancelReason;
    Date createTime;
    Date updateTime;
}
