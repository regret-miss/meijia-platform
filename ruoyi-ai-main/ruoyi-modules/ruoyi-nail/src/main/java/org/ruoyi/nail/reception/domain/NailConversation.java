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
@TableName("nail_conversation")
public class NailConversation extends TenantEntity {
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private Long channelUserId;
    private String channelCode;
    private String status;
    private Date lastMessageTime;
    private Date lastResponseTime;
    private Integer unresolvedCount;
    private Long handoffTaskId;
}

