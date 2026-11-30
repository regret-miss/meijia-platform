package org.ruoyi.nail.reception.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.ruoyi.common.tenant.core.TenantEntity;

import java.util.Date;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("nail_appointment_draft")
public class NailAppointmentDraft extends TenantEntity {
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private Long conversationId;
    private Long customerId;
    private Long serviceVariantId;
    private Long technicianId;
    private Long slotId;
    private String remark;
    private String status;
    private Integer version;
    private String confirmationHash;
    private Date expiresTime;
    private Long appointmentId;
    private String abandonReason;
}
