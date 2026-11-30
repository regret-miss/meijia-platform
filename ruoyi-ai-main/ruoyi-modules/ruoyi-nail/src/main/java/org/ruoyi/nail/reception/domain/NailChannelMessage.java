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
@TableName("nail_channel_message")
public class NailChannelMessage extends TenantEntity {
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private String channelCode;
    private String externalMessageId;
    private String externalUserId;
    private String senderNickname;
    private Long channelUserId;
    private Long conversationId;
    private Long replyToMessageId;
    private String direction;
    private String messageType;
    private String content;
    private String rawPayload;
    private Date receivedTime;
    private String processedStatus;
    private String requestId;
    private String requestHash;
    private Integer attemptCount;
    private Integer maxAttempts;
    private Date nextAttemptTime;
    private Date processingStartedTime;
    private String processingOwner;
    private Date leaseExpiresTime;
    private Date processedTime;
    private Date deadLetterTime;
    private Date sentTime;
    private String failureReason;
}
