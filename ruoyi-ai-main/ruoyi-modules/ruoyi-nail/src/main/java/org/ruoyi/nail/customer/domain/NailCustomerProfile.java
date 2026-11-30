package org.ruoyi.nail.customer.domain;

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
@TableName("nail_customer_profile")
public class NailCustomerProfile extends TenantEntity {
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private Long channelUserId;
    private String name;
    private String phoneMasked;
    private String tagsJson;
    private String preferenceJson;
    private Integer visitCount;
    private Long consumeTotalCent;
    private Date lastVisitTime;
    private Date nextRefillDate;
    private Boolean dormantFlag;
    private String status;
    @TableLogic
    private String delFlag;
}
