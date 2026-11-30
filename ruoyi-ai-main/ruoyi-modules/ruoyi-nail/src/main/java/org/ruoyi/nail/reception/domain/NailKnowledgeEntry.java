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
@TableName("nail_knowledge_entry")
public class NailKnowledgeEntry extends TenantEntity {
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private String requestId;
    private String requestHash;
    private Long documentId;
    private Integer chunkIndex;
    private Integer chunkCount;
    private String sourceName;
    private String title;
    private String entryType;
    private String content;
    private String tagsJson;
    private String vectorStatus;
    private String embeddingModel;
    private Integer embeddingDimension;
    private Integer indexedVersion;
    private Date indexedTime;
    private Integer version;
    private String status;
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
