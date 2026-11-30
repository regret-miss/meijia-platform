package org.ruoyi.nail.customer.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.ruoyi.common.tenant.core.TenantEntity;

import java.util.Date;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("nail_customer_channel_binding")
public class NailCustomerChannelBinding extends TenantEntity {
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private Long channelUserId;
    private Long customerId;
    private String status;
    @Version
    private Integer version;
    private String boundReason;
    private Long boundBy;
    private Date boundTime;
    private String unboundReason;
    private Long unboundBy;
    private Date unboundTime;
    @TableLogic
    private String delFlag;
}
