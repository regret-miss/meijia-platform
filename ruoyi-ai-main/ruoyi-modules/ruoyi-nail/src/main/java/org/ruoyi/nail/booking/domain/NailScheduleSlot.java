package org.ruoyi.nail.booking.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.ruoyi.common.tenant.core.TenantEntity;

import java.util.Date;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("nail_schedule_slot")
public class NailScheduleSlot extends TenantEntity {
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private String requestId;
    private String requestHash;
    private Long technicianId;
    private Date startTime;
    private Date endTime;
    private Integer capacity;
    private Integer bookedCount;
    private String status;
    @TableLogic
    private String delFlag;
}
