package org.ruoyi.nail.booking.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

@Data
@TableName("nail_appointment_transition")
public class NailAppointmentTransition {
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private String tenantId;
    private Long appointmentId;
    private String fromStatus;
    private String toStatus;
    private String reason;
    private String requestId;
    private String requestHash;
    private Long operatorId;
    private Date createTime;
}
