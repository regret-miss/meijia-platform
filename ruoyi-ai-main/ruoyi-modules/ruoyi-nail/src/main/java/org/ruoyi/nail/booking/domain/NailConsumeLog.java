package org.ruoyi.nail.booking.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

@Data
@TableName("nail_consume_log")
public class NailConsumeLog {
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private String tenantId;
    private Long checkinId;
    private Long appointmentId;
    private Long customerId;
    private Long serviceVariantId;
    private Integer amountCent;
    private Date consumedTime;
    private Integer refillCycleDays;
    private Long operatorId;
    private String requestId;
    private Date createTime;
}
