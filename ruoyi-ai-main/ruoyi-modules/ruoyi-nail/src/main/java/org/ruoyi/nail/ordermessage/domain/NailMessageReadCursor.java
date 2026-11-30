package org.ruoyi.nail.ordermessage.domain;

import lombok.Data;

import java.util.Date;

/** Per-reader cursor for unread counts and offline catch-up. */
@Data
public class NailMessageReadCursor {
    private Long id;
    private String tenantId;
    private Long conversationId;
    private String readerType;
    private Long readerId;
    private Long lastReadMessageId;
    private Date updateTime;
}
