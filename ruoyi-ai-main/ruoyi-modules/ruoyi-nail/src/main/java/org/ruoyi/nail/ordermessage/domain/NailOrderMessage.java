package org.ruoyi.nail.ordermessage.domain;

import lombok.Data;

import java.util.Date;

/** Chat line or structured system event; weak-network resends dedupe on clientMessageId. */
@Data
public class NailOrderMessage {
    private Long id;
    private String tenantId;
    private Long conversationId;
    private String senderType;
    private Long senderId;
    private String clientMessageId;
    private String eventType;
    private String body;
    private String payload;
    private Date createTime;
}
