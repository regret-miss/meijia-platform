package org.ruoyi.nail.reception.domain;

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
@TableName("nail_knowledge_document")
public class NailKnowledgeDocument extends TenantEntity {
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private String requestId;
    private String requestHash;
    private String fileName;
    private String mimeType;
    private Long fileSize;
    private String sha256;
    private String objectKey;
    private String entryType;
    private String tagsJson;
    private Integer chunkCount;
    private Integer characterCount;
    private String status;
    private String failureReason;
    private Integer version;
    private Long ownerId;
    private Long reviewerId;
    private Date submittedTime;
    private Date approvedTime;
    private Date effectiveTime;
    private Date expiresTime;
    private String revokeReason;
    @TableLogic
    private String delFlag;
}
