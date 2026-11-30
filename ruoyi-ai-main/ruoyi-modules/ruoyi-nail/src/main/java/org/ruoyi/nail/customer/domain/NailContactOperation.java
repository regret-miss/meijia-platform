package org.ruoyi.nail.customer.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

@Data
@TableName("nail_contact_operation")
public class NailContactOperation {
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private String tenantId;
    private String requestId;
    private String requestHash;
    private String operation;
    private Long channelUserId;
    private String fromStatus;
    private String toStatus;
    private Long sourceCustomerId;
    private Long targetCustomerId;
    private String reason;
    private Long operatorId;
    private Long rollbackOfId;
    private Long rolledBackById;
    private Date createTime;
}
