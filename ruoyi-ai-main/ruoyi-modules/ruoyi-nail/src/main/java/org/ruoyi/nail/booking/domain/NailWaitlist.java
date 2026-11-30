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
@TableName("nail_waitlist")
public class NailWaitlist extends TenantEntity {
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private String requestId;
    private String requestHash;
    private Long customerId;
    private Long serviceVariantId;
    private Date preferredStartTime;
    private Date preferredEndTime;
    private String status;
    private Date notifiedTime;
    private Date expireTime;
    @TableLogic
    private String delFlag;
}
