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
@TableName("nail_data_subject_request")
public class NailDataSubjectRequest extends TenantEntity {
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private String requestId;
    private String requestHash;
    private Long channelUserId;
    private String requestType;
    private String status;
    private String subjectHash;
    private String reason;
    private String resultJson;
    private String resourceCountsJson;
    private String evidenceHash;
    private Long requestedBy;
    private Date completedTime;
    private Date expiresTime;
}
