package org.ruoyi.nail.customer.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.ruoyi.common.tenant.core.TenantEntity;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("nail_channel_user")
public class NailChannelUser extends TenantEntity {
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private String requestId;
    private String requestHash;
    private String channelCode;
    private String externalUserId;
    private String unionId;
    private String nickname;
    private String avatarUrl;
    private String phoneMasked;
    private String status;
    @TableLogic
    private String delFlag;
}
