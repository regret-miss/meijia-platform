package org.ruoyi.nail.booking.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

@Data
@TableName("nail_checkin")
public class NailCheckin {
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private String tenantId;
    private Long appointmentId;
    private Long customerId;
    private Date checkinTime;
    private Long operatorId;
    private String requestId;
    private String requestHash;
    private String remark;
    private Date createTime;
}
