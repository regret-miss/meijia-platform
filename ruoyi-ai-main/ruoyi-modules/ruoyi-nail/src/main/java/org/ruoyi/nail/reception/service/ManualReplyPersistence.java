package org.ruoyi.nail.reception.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.customer.domain.NailChannelUser;
import org.ruoyi.nail.customer.mapper.NailChannelUserMapper;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.domain.NailChannelMessage;
import org.ruoyi.nail.reception.domain.NailConversation;
import org.ruoyi.nail.reception.domain.ReceptionConversationStatus;
import org.ruoyi.nail.reception.mapper.NailChannelMessageMapper;
import org.ruoyi.nail.reception.mapper.NailConversationMapper;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.request.NailRequestIds;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;

@Service
@RequiredArgsConstructor
public class ManualReplyPersistence {
    private final NailConversationMapper conversationMapper;
    private final NailChannelUserMapper channelUserMapper;
    private final NailChannelMessageMapper messageMapper;
    private final ReceptionProperties properties;

    @Transactional(rollbackFor = Exception.class)
    public ManualReplyDelivery prepare(String tenantId, Long conversationId, Long inboundMessageId,
                                       String requestId, String content) {
        String validRequestId = NailRequestIds.requireValid(requestId);
        String normalized = content == null ? "" : content.trim();
        if (normalized.isEmpty() || normalized.length() > 4000) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_INPUT_INVALID);
        }
        String requestHash = ReceptionHashes.sha256("MANUAL_REPLY", String.valueOf(conversationId),
            String.valueOf(inboundMessageId), normalized);
        NailChannelMessage existing = findByRequest(tenantId, validRequestId);
        if (existing != null) {
            if (!requestHash.equals(existing.getRequestHash()) || !conversationId.equals(existing.getConversationId())) {
                throw new NailBusinessException(NailErrorCode.RECEPTION_REQUEST_CONFLICT);
            }
            return delivery(existing);
        }
        NailConversation conversation = conversationMapper.selectOne(Wrappers.<NailConversation>lambdaQuery()
            .eq(NailConversation::getTenantId, tenantId).eq(NailConversation::getId, conversationId)
            .last("limit 1"), false);
        if (conversation == null) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_CONVERSATION_NOT_FOUND);
        }
        if (!ReceptionConversationStatus.HANDOFF.equals(conversation.getStatus())
            && !ReceptionConversationStatus.MANUAL_ACTIVE.equals(conversation.getStatus())) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_CONVERSATION_STATE_INVALID);
        }
        NailChannelMessage inbound = messageMapper.selectOne(Wrappers.<NailChannelMessage>lambdaQuery()
            .eq(NailChannelMessage::getTenantId, tenantId).eq(NailChannelMessage::getId, inboundMessageId)
            .eq(NailChannelMessage::getConversationId, conversationId)
            .eq(NailChannelMessage::getDirection, "INBOUND").last("limit 1"), false);
        if (inbound == null) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_MESSAGE_NOT_FOUND);
        }
        // 若该客户消息已存在自动转人工回执或前序人工回复，仍允许店员在 HANDOFF / MANUAL_ACTIVE
        // 会话下继续回复；此时将 replyToMessageId 置空以避免触发 uk_nail_channel_reply 唯一索引冲突，
        // 幂等性仍由 uk_nail_channel_request (tenant_id, request_id) + requestHash 严格保证。
        NailChannelMessage handled = findReplyTo(tenantId, inboundMessageId);
        Long replyTargetId = handled == null ? inboundMessageId : null;
        NailChannelUser user = channelUserMapper.selectOne(Wrappers.<NailChannelUser>lambdaQuery()
            .eq(NailChannelUser::getTenantId, tenantId)
            .eq(NailChannelUser::getId, conversation.getChannelUserId()).last("limit 1"), false);
        if (user == null) {
            throw new NailBusinessException(NailErrorCode.CUSTOMER_NOT_FOUND);
        }
        NailChannelMessage message = new NailChannelMessage();
        message.setTenantId(tenantId);
        message.setChannelCode(conversation.getChannelCode());
        message.setExternalMessageId(ReceptionHashes.stableRequestId("manual-out", tenantId, validRequestId));
        message.setExternalUserId(user.getExternalUserId());
        message.setSenderNickname("");
        message.setChannelUserId(user.getId());
        message.setConversationId(conversationId);
        message.setReplyToMessageId(replyTargetId);
        message.setDirection("OUTBOUND");
        message.setMessageType("TEXT");
        message.setContent(normalized);
        message.setReceivedTime(new Date());
        message.setProcessedStatus("PENDING_SEND");
        message.setRequestId(validRequestId);
        message.setRequestHash(requestHash);
        message.setAttemptCount(0);
        message.setMaxAttempts(properties.getMaxAttempts());
        message.setFailureReason("");
        try {
            messageMapper.insert(message);
            return delivery(message);
        } catch (DuplicateKeyException race) {
            NailChannelMessage raced = findByRequest(tenantId, validRequestId);
            if (raced == null) {
                if (replyTargetId != null && findReplyTo(tenantId, inboundMessageId) != null) {
                    message.setId(null);
                    message.setReplyToMessageId(null);
                    messageMapper.insert(message);
                    return delivery(message);
                }
                throw race;
            }
            if (!requestHash.equals(raced.getRequestHash())) {
                throw new NailBusinessException(NailErrorCode.RECEPTION_REQUEST_CONFLICT);
            }
            return delivery(raced);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public NailChannelMessage complete(String tenantId, Long messageId, Long conversationId,
                                       String externalMessageId) {
        Date now = new Date();
        messageMapper.update(null, Wrappers.<NailChannelMessage>lambdaUpdate()
            .eq(NailChannelMessage::getTenantId, tenantId).eq(NailChannelMessage::getId, messageId)
            .in(NailChannelMessage::getProcessedStatus, "PENDING_SEND", "SEND_FAILED")
            .set(NailChannelMessage::getExternalMessageId, externalMessageId)
            .set(NailChannelMessage::getProcessedStatus, "SENT")
            .set(NailChannelMessage::getSentTime, now).set(NailChannelMessage::getProcessedTime, now)
            .set(NailChannelMessage::getFailureReason, "").set(NailChannelMessage::getUpdateTime, now));
        conversationMapper.update(null, Wrappers.<NailConversation>lambdaUpdate()
            .eq(NailConversation::getTenantId, tenantId).eq(NailConversation::getId, conversationId)
            .set(NailConversation::getLastResponseTime, now).set(NailConversation::getUpdateTime, now));
        conversationMapper.update(null, Wrappers.<NailConversation>lambdaUpdate()
            .eq(NailConversation::getTenantId, tenantId).eq(NailConversation::getId, conversationId)
            .eq(NailConversation::getStatus, ReceptionConversationStatus.HANDOFF)
            .set(NailConversation::getStatus, ReceptionConversationStatus.MANUAL_ACTIVE)
            .set(NailConversation::getUpdateTime, now));
        return requireMessage(tenantId, messageId);
    }

    @Transactional(rollbackFor = Exception.class)
    public void fail(String tenantId, Long messageId, String reason) {
        messageMapper.update(null, Wrappers.<NailChannelMessage>lambdaUpdate()
            .eq(NailChannelMessage::getTenantId, tenantId).eq(NailChannelMessage::getId, messageId)
            .in(NailChannelMessage::getProcessedStatus, "PENDING_SEND", "SEND_FAILED")
            .set(NailChannelMessage::getProcessedStatus, "SEND_FAILED")
            .set(NailChannelMessage::getFailureReason, reason).set(NailChannelMessage::getUpdateTime, new Date()));
    }

    public NailChannelMessage requireMessage(String tenantId, Long messageId) {
        NailChannelMessage message = messageMapper.selectOne(Wrappers.<NailChannelMessage>lambdaQuery()
            .eq(NailChannelMessage::getTenantId, tenantId).eq(NailChannelMessage::getId, messageId)
            .last("limit 1"), false);
        if (message == null) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_MESSAGE_NOT_FOUND);
        }
        return message;
    }

    private NailChannelMessage findByRequest(String tenantId, String requestId) {
        return messageMapper.selectOne(Wrappers.<NailChannelMessage>lambdaQuery()
            .eq(NailChannelMessage::getTenantId, tenantId)
            .eq(NailChannelMessage::getRequestId, requestId).last("limit 1"), false);
    }

    private NailChannelMessage findReplyTo(String tenantId, Long inboundMessageId) {
        return messageMapper.selectOne(Wrappers.<NailChannelMessage>lambdaQuery()
            .eq(NailChannelMessage::getTenantId, tenantId)
            .eq(NailChannelMessage::getReplyToMessageId, inboundMessageId)
            .eq(NailChannelMessage::getDirection, "OUTBOUND").last("limit 1"), false);
    }

    private static ManualReplyDelivery delivery(NailChannelMessage message) {
        return new ManualReplyDelivery(message.getId(), message.getTenantId(), message.getChannelCode(),
            message.getExternalUserId(), message.getContent(), message.getRequestId(),
            message.getProcessedStatus(), message.getConversationId());
    }
}
