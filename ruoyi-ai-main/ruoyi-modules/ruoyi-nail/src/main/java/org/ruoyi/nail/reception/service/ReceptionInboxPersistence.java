package org.ruoyi.nail.reception.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.reception.channel.ChannelMessage;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.domain.NailChannelMessage;
import org.ruoyi.nail.reception.mapper.NailChannelMessageMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ReceptionInboxPersistence {
    private final NailChannelMessageMapper messageMapper;
    private final ReceptionProperties properties;

    @Transactional(rollbackFor = Exception.class)
    public AcceptedInbound persistInbound(String tenantId, String channelCode, ChannelMessage normalized) {
        NailChannelMessage existing = find(tenantId, channelCode, normalized.externalMessageId());
        if (existing != null) {
            return new AcceptedInbound(existing.getId(), false);
        }
        NailChannelMessage message = new NailChannelMessage();
        message.setTenantId(tenantId);
        message.setChannelCode(channelCode);
        message.setExternalMessageId(normalized.externalMessageId());
        message.setExternalUserId(normalized.externalUserId());
        message.setSenderNickname(normalized.nickname());
        message.setDirection("INBOUND");
        message.setMessageType(normalized.messageType());
        message.setContent(normalized.content());
        message.setRawPayload(normalized.rawPayload());
        message.setReceivedTime(normalized.receivedTime());
        message.setProcessedStatus("PENDING");
        message.setRequestId(ReceptionHashes.stableRequestId("in", tenantId, channelCode,
            normalized.externalMessageId()));
        message.setRequestHash(ReceptionHashes.sha256(normalized.externalUserId(), normalized.messageType(),
            normalized.content(), normalized.rawPayload()));
        message.setAttemptCount(0);
        message.setMaxAttempts(properties.getMaxAttempts());
        message.setFailureReason("");
        try {
            messageMapper.insert(message);
            return new AcceptedInbound(message.getId(), true);
        } catch (DuplicateKeyException race) {
            NailChannelMessage raced = find(tenantId, channelCode, normalized.externalMessageId());
            if (raced == null) {
                throw race;
            }
            return new AcceptedInbound(raced.getId(), false);
        }
    }

    private NailChannelMessage find(String tenantId, String channelCode, String externalMessageId) {
        return messageMapper.selectOne(Wrappers.<NailChannelMessage>lambdaQuery()
            .eq(NailChannelMessage::getTenantId, tenantId)
            .eq(NailChannelMessage::getChannelCode, channelCode)
            .eq(NailChannelMessage::getExternalMessageId, externalMessageId)
            .last("limit 1"), false);
    }
}
