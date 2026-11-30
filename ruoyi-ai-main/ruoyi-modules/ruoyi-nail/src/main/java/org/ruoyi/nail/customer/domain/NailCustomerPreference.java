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
@TableName("nail_customer_preference")
public class NailCustomerPreference extends TenantEntity {
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private Long customerId;
    private String preferenceKey;
    private String preferenceValue;
    private String sourceType;
    private String sourceChannel;
    private String sourceReference;
    private String status;
    private Long confirmedBy;
    private Date confirmedTime;
    private Long revokedBy;
    private Date revokedTime;
    private String revokeReason;
    private String createRequestId;
    private String createRequestHash;
    private String revokeRequestId;
    private String revokeRequestHash;
    @Version
    private Integer version;
    @TableLogic
    private String delFlag;
}
