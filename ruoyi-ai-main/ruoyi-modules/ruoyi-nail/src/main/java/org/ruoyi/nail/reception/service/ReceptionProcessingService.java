package org.ruoyi.nail.reception.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.customer.domain.NailChannelUser;
import org.ruoyi.nail.customer.domain.ChannelContactStatus;
import org.ruoyi.nail.customer.domain.CustomerChannelBindingStatus;
import org.ruoyi.nail.customer.domain.NailCustomerChannelBinding;
import org.ruoyi.nail.customer.domain.NailCustomerProfile;
import org.ruoyi.nail.customer.mapper.NailChannelUserMapper;
import org.ruoyi.nail.customer.mapper.NailCustomerChannelBindingMapper;
import org.ruoyi.nail.customer.mapper.NailCustomerProfileMapper;
import org.ruoyi.nail.reception.domain.NailChannelMessage;
import org.ruoyi.nail.reception.domain.NailConversation;
import org.ruoyi.nail.reception.domain.NailHandoffTask;
import org.ruoyi.nail.reception.domain.ReceptionConversationStatus;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.policy.ReceptionPolicyEngine;
import org.ruoyi.nail.reception.rag.KnowledgeEvidence;
import org.ruoyi.nail.reception.runtime.ReceptionAgentRuntime;
import org.ruoyi.nail.reception.mapper.NailChannelMessageMapper;
import org.ruoyi.nail.reception.mapper.NailConversationMapper;
import org.ruoyi.nail.reception.mapper.NailHandoffTaskMapper;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class ReceptionProcessingService {
    private final NailChannelMessageMapper messageMapper;
    private final NailChannelUserMapper channelUserMapper;
    private final NailCustomerChannelBindingMapper bindingMapper;
    private final NailCustomerProfileMapper customerMapper;
    private final NailConversationMapper conversationMapper;
    private final NailHandoffTaskMapper handoffMapper;
    private final ReceptionAgentRuntime agentRuntime;
    private final ObjectMapper objectMapper;
    private final ReceptionProperties receptionProperties;

    @Transactional(rollbackFor = Exception.class)
    public PreparedDelivery prepare(String tenantId, Long inboundMessageId, String processingOwner) {
        NailChannelMessage inbound = requireInbound(tenantId, inboundMessageId);
        NailChannelUser channelUser = upsertChannelUser(tenantId, inbound);
        NailCustomerProfile customer = upsertCustomer(tenantId, channelUser, inbound.getSenderNickname());
        NailConversation conversation = upsertConversation(tenantId, channelUser, inbound);
        attachInbound(tenantId, inbound.getId(), channelUser.getId(), conversation.getId());

        NailChannelMessage existingReply = findReply(tenantId, inbound.getId());
        if (existingReply != null) {
            return delivery(existingReply, inbound.getExternalUserId(), conversation.getId());
        }

        if (ReceptionConversationStatus.blocksAi(conversation.getStatus())) {
            queueForManual(tenantId, conversation, inbound);
            return PreparedDelivery.suppressed(tenantId, conversation.getId());
        }

        ReceptionDecision decision = agentRuntime.execute(tenantId, conversation.getId(), inbound.getId(),
            inbound.getContent());
        Long handoffId = null;
        if (decision.handoff()) {
            handoffId = createHandoff(tenantId, inbound, conversation, customer, decision);
            agentRuntime.linkHandoff(tenantId, inbound.getId(), handoffId);
        }
        NailChannelMessage outbound = persistOutbound(tenantId, inbound, channelUser, conversation,
            decision.reply(), decision);
        updateConversation(tenantId, conversation.getId(), inbound.getReceivedTime(), handoffId,
            decision.handoff());
        return delivery(outbound, inbound.getExternalUserId(), conversation.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public void complete(String tenantId, Long inboundMessageId, String processingOwner,
                         PreparedDelivery delivery,
                         String externalMessageId) {
        Date now = new Date();
        messageMapper.update(null, Wrappers.<NailChannelMessage>lambdaUpdate()
            .eq(NailChannelMessage::getTenantId, tenantId)
            .eq(NailChannelMessage::getId, delivery.outboundMessageId())
            .in(NailChannelMessage::getProcessedStatus, List.of("PENDING_SEND", "SEND_FAILED"))
            .set(NailChannelMessage::getExternalMessageId, externalMessageId)
            .set(NailChannelMessage::getProcessedStatus, "SENT")
            .set(NailChannelMessage::getSentTime, now)
            .set(NailChannelMessage::getProcessedTime, now)
            .set(NailChannelMessage::getFailureReason, "")
            .set(NailChannelMessage::getUpdateTime, now));
        messageMapper.markProcessed(tenantId, inboundMessageId, processingOwner, now);
        conversationMapper.update(null, Wrappers.<NailConversation>lambdaUpdate()
            .eq(NailConversation::getTenantId, tenantId)
            .eq(NailConversation::getId, delivery.conversationId())
            .set(NailConversation::getLastResponseTime, now)
            .set(NailConversation::getUpdateTime, now));
    }

    @Transactional(rollbackFor = Exception.class)
    public void completeSuppressed(String tenantId, Long inboundMessageId, String processingOwner) {
        messageMapper.markProcessed(tenantId, inboundMessageId, processingOwner, new Date());
    }

    @Transactional(rollbackFor = Exception.class)
    public void fail(String tenantId, Long inboundMessageId, String processingOwner,
                     String reason, Date nextAttemptTime) {
        Date now = new Date();
        messageMapper.update(null, Wrappers.<NailChannelMessage>lambdaUpdate()
            .eq(NailChannelMessage::getTenantId, tenantId)
            .eq(NailChannelMessage::getReplyToMessageId, inboundMessageId)
            .eq(NailChannelMessage::getDirection, "OUTBOUND")
            .in(NailChannelMessage::getProcessedStatus, List.of("PENDING_SEND", "SEND_FAILED"))
            .set(NailChannelMessage::getProcessedStatus, "SEND_FAILED")
            .set(NailChannelMessage::getFailureReason, reason)
            .set(NailChannelMessage::getUpdateTime, now));
        messageMapper.markFailed(tenantId, inboundMessageId, processingOwner, reason, nextAttemptTime, now);
    }

    private NailChannelMessage requireInbound(String tenantId, Long messageId) {
        NailChannelMessage message = messageMapper.selectOne(Wrappers.<NailChannelMessage>lambdaQuery()
            .eq(NailChannelMessage::getTenantId, tenantId).eq(NailChannelMessage::getId, messageId)
            .eq(NailChannelMessage::getDirection, "INBOUND").last("limit 1"), false);
        if (message == null) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_MESSAGE_NOT_FOUND);
        }
        if (!"PROCESSING".equals(message.getProcessedStatus())) {
            throw new IllegalStateException("Inbound message is not claimed for processing");
        }
        return message;
    }

    private NailChannelUser upsertChannelUser(String tenantId, NailChannelMessage inbound) {
        NailChannelUser existing = channelUserMapper.selectOne(Wrappers.<NailChannelUser>lambdaQuery()
            .eq(NailChannelUser::getTenantId, tenantId)
            .eq(NailChannelUser::getChannelCode, inbound.getChannelCode())
            .eq(NailChannelUser::getExternalUserId, inbound.getExternalUserId())
            .last("limit 1"), false);
        if (existing != null) {
            if (inbound.getSenderNickname() != null && !inbound.getSenderNickname().isBlank()
                && !inbound.getSenderNickname().equals(existing.getNickname())) {
                channelUserMapper.update(null, Wrappers.<NailChannelUser>lambdaUpdate()
                    .eq(NailChannelUser::getTenantId, tenantId).eq(NailChannelUser::getId, existing.getId())
                    .set(NailChannelUser::getNickname, inbound.getSenderNickname()));
                existing.setNickname(inbound.getSenderNickname());
            }
            return existing;
        }
        NailChannelUser user = new NailChannelUser();
        user.setTenantId(tenantId);
        user.setRequestId(ReceptionHashes.stableRequestId("contact", tenantId, inbound.getChannelCode(),
            inbound.getExternalUserId()));
        user.setRequestHash(ReceptionHashes.sha256(inbound.getChannelCode(), inbound.getExternalUserId()));
        user.setChannelCode(inbound.getChannelCode());
        user.setExternalUserId(inbound.getExternalUserId());
        user.setUnionId("");
        user.setNickname(inbound.getSenderNickname() == null ? "" : inbound.getSenderNickname());
        user.setAvatarUrl("");
        user.setPhoneMasked("");
        user.setStatus(ChannelContactStatus.CONTACT);
        user.setDelFlag("0");
        try {
            channelUserMapper.insert(user);
            return user;
        } catch (DuplicateKeyException race) {
            NailChannelUser raced = channelUserMapper.selectOne(Wrappers.<NailChannelUser>lambdaQuery()
                .eq(NailChannelUser::getTenantId, tenantId)
                .eq(NailChannelUser::getChannelCode, inbound.getChannelCode())
                .eq(NailChannelUser::getExternalUserId, inbound.getExternalUserId())
                .last("limit 1"), false);
            if (raced == null) {
                throw race;
            }
            return raced;
        }
    }

    private NailCustomerProfile upsertCustomer(String tenantId, NailChannelUser user, String nickname) {
        NailCustomerChannelBinding binding = bindingMapper.selectOne(
            Wrappers.<NailCustomerChannelBinding>lambdaQuery()
                .eq(NailCustomerChannelBinding::getTenantId, tenantId)
                .eq(NailCustomerChannelBinding::getChannelUserId, user.getId())
                .last("limit 1"), false);
        if (binding != null) {
            if (!CustomerChannelBindingStatus.ACTIVE.equals(binding.getStatus())) {
                return null;
            }
            return customerMapper.selectOne(Wrappers.<NailCustomerProfile>lambdaQuery()
                .eq(NailCustomerProfile::getTenantId, tenantId)
                .eq(NailCustomerProfile::getId, binding.getCustomerId())
                .eq(NailCustomerProfile::getStatus, "ACTIVE")
                .last("limit 1"), false);
        }
        if (!ChannelContactStatus.canOwnCustomerProfile(user.getStatus())) {
            return null;
        }
        NailCustomerProfile existing = customerMapper.selectOne(Wrappers.<NailCustomerProfile>lambdaQuery()
            .eq(NailCustomerProfile::getTenantId, tenantId)
            .eq(NailCustomerProfile::getChannelUserId, user.getId()).last("limit 1"), false);
        if (existing != null) {
            ensureBinding(tenantId, user.getId(), existing.getId());
            return existing;
        }
        NailCustomerProfile customer = new NailCustomerProfile();
        customer.setTenantId(tenantId);
        customer.setChannelUserId(user.getId());
        customer.setName(nickname == null ? "" : nickname);
        customer.setPhoneMasked("");
        customer.setTagsJson("[]");
        customer.setPreferenceJson("{}");
        customer.setVisitCount(0);
        customer.setConsumeTotalCent(0L);
        customer.setDormantFlag(false);
        customer.setStatus("ACTIVE");
        customer.setDelFlag("0");
        try {
            customerMapper.insert(customer);
            ensureBinding(tenantId, user.getId(), customer.getId());
            return customer;
        } catch (DuplicateKeyException race) {
            NailCustomerProfile raced = customerMapper.selectOne(Wrappers.<NailCustomerProfile>lambdaQuery()
                .eq(NailCustomerProfile::getTenantId, tenantId)
                .eq(NailCustomerProfile::getChannelUserId, user.getId()).last("limit 1"), false);
            if (raced == null) {
                throw race;
            }
            ensureBinding(tenantId, user.getId(), raced.getId());
            return raced;
        }
    }

    private void ensureBinding(String tenantId, Long channelUserId, Long customerId) {
        NailCustomerChannelBinding binding = new NailCustomerChannelBinding();
        binding.setTenantId(tenantId);
        binding.setChannelUserId(channelUserId);
        binding.setCustomerId(customerId);
        binding.setStatus(CustomerChannelBindingStatus.ACTIVE);
        binding.setVersion(0);
        binding.setBoundReason("客户联系人规则建档");
        binding.setBoundTime(new Date());
        binding.setUnboundReason("");
        binding.setDelFlag("0");
        try {
            bindingMapper.insert(binding);
        } catch (DuplicateKeyException race) {
            NailCustomerChannelBinding existing = bindingMapper.selectOne(
                Wrappers.<NailCustomerChannelBinding>lambdaQuery()
                    .eq(NailCustomerChannelBinding::getTenantId, tenantId)
                    .eq(NailCustomerChannelBinding::getChannelUserId, channelUserId)
                    .last("limit 1"), false);
            if (existing == null || !CustomerChannelBindingStatus.ACTIVE.equals(existing.getStatus())
                || !customerId.equals(existing.getCustomerId())) {
                throw race;
            }
        }
    }

    private NailConversation upsertConversation(String tenantId, NailChannelUser user,
                                                 NailChannelMessage inbound) {
        NailConversation existing = conversationMapper.selectOne(Wrappers.<NailConversation>lambdaQuery()
            .eq(NailConversation::getTenantId, tenantId)
            .eq(NailConversation::getChannelUserId, user.getId())
            .eq(NailConversation::getChannelCode, inbound.getChannelCode()).last("limit 1"), false);
        if (existing != null) {
            return existing;
        }
        NailConversation conversation = new NailConversation();
        conversation.setTenantId(tenantId);
        conversation.setChannelUserId(user.getId());
        conversation.setChannelCode(inbound.getChannelCode());
        conversation.setStatus(ReceptionConversationStatus.AI_ACTIVE);
        conversation.setLastMessageTime(inbound.getReceivedTime());
        conversation.setUnresolvedCount(0);
        try {
            conversationMapper.insert(conversation);
            return conversation;
        } catch (DuplicateKeyException race) {
            NailConversation raced = conversationMapper.selectOne(Wrappers.<NailConversation>lambdaQuery()
                .eq(NailConversation::getTenantId, tenantId)
                .eq(NailConversation::getChannelUserId, user.getId())
                .eq(NailConversation::getChannelCode, inbound.getChannelCode()).last("limit 1"), false);
            if (raced == null) {
                throw race;
            }
            return raced;
        }
    }

    private void attachInbound(String tenantId, Long inboundId, Long channelUserId, Long conversationId) {
        messageMapper.update(null, Wrappers.<NailChannelMessage>lambdaUpdate()
            .eq(NailChannelMessage::getTenantId, tenantId).eq(NailChannelMessage::getId, inboundId)
            .eq(NailChannelMessage::getProcessedStatus, "PROCESSING")
            .set(NailChannelMessage::getChannelUserId, channelUserId)
            .set(NailChannelMessage::getConversationId, conversationId));
    }

    private NailChannelMessage persistOutbound(String tenantId, NailChannelMessage inbound,
                                                NailChannelUser user, NailConversation conversation,
                                                String content, ReceptionDecision decision) {
        NailChannelMessage outbound = new NailChannelMessage();
        outbound.setTenantId(tenantId);
        outbound.setChannelCode(inbound.getChannelCode());
        outbound.setExternalMessageId(ReceptionHashes.stableRequestId("out", tenantId,
            inbound.getChannelCode(), inbound.getExternalMessageId()));
        outbound.setExternalUserId(inbound.getExternalUserId());
        outbound.setSenderNickname("");
        outbound.setChannelUserId(user.getId());
        outbound.setConversationId(conversation.getId());
        outbound.setReplyToMessageId(inbound.getId());
        outbound.setDirection("OUTBOUND");
        outbound.setMessageType("TEXT");
        outbound.setContent(content);
        // 引用溯源：出站消息携带决策依据摘要（不随客户消息下发，仅管理端时间线可读）
        outbound.setRawPayload(evidenceSummary(decision == null ? List.of() : decision.evidence()));
        outbound.setReceivedTime(new Date());
        outbound.setProcessedStatus("PENDING_SEND");
        outbound.setRequestId(ReceptionHashes.stableRequestId("reply", tenantId,
            String.valueOf(inbound.getId())));
        outbound.setRequestHash(ReceptionHashes.sha256(content));
        outbound.setAttemptCount(0);
        outbound.setMaxAttempts(inbound.getMaxAttempts());
        outbound.setFailureReason("");
        try {
            messageMapper.insert(outbound);
            return outbound;
        } catch (DuplicateKeyException race) {
            NailChannelMessage raced = findReply(tenantId, inbound.getId());
            if (raced == null) {
                throw race;
            }
            return raced;
        }
    }

    private Long createHandoff(String tenantId, NailChannelMessage inbound, NailConversation conversation,
                               NailCustomerProfile customer, ReceptionDecision decision) {
        NailHandoffTask existing = handoffMapper.selectOne(Wrappers.<NailHandoffTask>lambdaQuery()
            .eq(NailHandoffTask::getTenantId, tenantId)
            .eq(NailHandoffTask::getConversationId, conversation.getId())
            .eq(NailHandoffTask::getSourceMessageId, inbound.getId()).last("limit 1"), false);
        if (existing != null) {
            return existing.getId();
        }
        List<NailChannelMessage> recent = messageMapper.selectList(Wrappers.<NailChannelMessage>lambdaQuery()
            .eq(NailChannelMessage::getTenantId, tenantId)
            .eq(NailChannelMessage::getConversationId, conversation.getId())
            .orderByDesc(NailChannelMessage::getCreateTime).last("limit 10"));
        List<Map<String, Object>> timeline = recent.stream().map(message -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("messageId", message.getId());
            item.put("direction", message.getDirection());
            item.put("content", message.getContent());
            item.put("time", message.getCreateTime());
            return item;
        }).toList();
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("intent", decision.intent());
        summary.put("confidence", decision.confidence());
        summary.put("latestQuestion", inbound.getContent());
        summary.put("customerId", customer == null ? null : customer.getId());

        NailHandoffTask task = new NailHandoffTask();
        task.setTenantId(tenantId);
        task.setConversationId(conversation.getId());
        task.setCustomerId(customer == null ? null : customer.getId());
        task.setSourceMessageId(inbound.getId());
        task.setRequestId(ReceptionHashes.stableRequestId("handoff", tenantId,
            String.valueOf(inbound.getId())));
        task.setRequestHash(ReceptionHashes.sha256(decision.handoffTrigger(), decision.handoffReason()));
        task.setTriggerType(decision.handoffTrigger());
        task.setReason(decision.handoffReason());
        task.setSummaryJson(toJson(summary));
        task.setRecentMessagesJson(toJson(timeline));
        task.setToolsJson(toJson(decision.tools()));
        task.setStatus("OPEN");
        task.setFirstResponseDeadline(Date.from(new Date().toInstant().plus(
            receptionProperties.getHandoffFirstResponseSla())));
        task.setEscalationLevel(0);
        task.setResolutionNote("");
        task.setCloseReason("");
        try {
            handoffMapper.insert(task);
            return task.getId();
        } catch (DuplicateKeyException race) {
            NailHandoffTask raced = handoffMapper.selectOne(Wrappers.<NailHandoffTask>lambdaQuery()
                .eq(NailHandoffTask::getTenantId, tenantId)
                .eq(NailHandoffTask::getConversationId, conversation.getId())
                .eq(NailHandoffTask::getSourceMessageId, inbound.getId()).last("limit 1"), false);
            if (raced == null) {
                throw race;
            }
            return raced.getId();
        }
    }

    private void updateConversation(String tenantId, Long conversationId, Date lastMessageTime,
                                    Long handoffId, boolean handoff) {
        conversationMapper.update(null, Wrappers.<NailConversation>lambdaUpdate()
            .eq(NailConversation::getTenantId, tenantId).eq(NailConversation::getId, conversationId)
            .set(NailConversation::getLastMessageTime, lastMessageTime)
            .set(handoff, NailConversation::getStatus, ReceptionConversationStatus.HANDOFF)
            .set(handoff, NailConversation::getHandoffTaskId, handoffId)
            .setSql(handoff, "unresolved_count = unresolved_count + 1"));
    }

    private void queueForManual(String tenantId, NailConversation conversation, NailChannelMessage inbound) {
        conversationMapper.update(null, Wrappers.<NailConversation>lambdaUpdate()
            .eq(NailConversation::getTenantId, tenantId).eq(NailConversation::getId, conversation.getId())
            .set(NailConversation::getLastMessageTime, inbound.getReceivedTime())
            .setSql(!ReceptionConversationStatus.CLOSED.equals(conversation.getStatus()),
                "unresolved_count = unresolved_count + 1")
            .set(NailConversation::getUpdateTime, new Date()));
    }

    private NailChannelMessage findReply(String tenantId, Long inboundMessageId) {
        return messageMapper.selectOne(Wrappers.<NailChannelMessage>lambdaQuery()
            .eq(NailChannelMessage::getTenantId, tenantId)
            .eq(NailChannelMessage::getDirection, "OUTBOUND")
            .eq(NailChannelMessage::getReplyToMessageId, inboundMessageId).last("limit 1"), false);
    }

    private static PreparedDelivery delivery(NailChannelMessage outbound, String externalUserId,
                                             Long conversationId) {
        return new PreparedDelivery(outbound.getId(), outbound.getTenantId(), outbound.getChannelCode(),
            externalUserId, outbound.getMessageType(), outbound.getContent(), outbound.getRequestId(),
            conversationId, "SENT".equals(outbound.getProcessedStatus()), outbound.getExternalMessageId(), false);
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("Failed to serialize reception handoff evidence", failure);
        }
    }

    /** 出站消息证据摘要：entryId/标题/类型/得分；对于 CARD_* 富媒体卡片附带结构化 meta 供 C 端渲染。 */
    private String evidenceSummary(List<KnowledgeEvidence> evidence) {
        if (evidence == null || evidence.isEmpty()) {
            return null;
        }
        List<Map<String, Object>> summaries = evidence.stream().map(item -> {
            Map<String, Object> summary = new LinkedHashMap<>();
            summary.put("entryId", item.entryId());
            summary.put("title", item.title());
            summary.put("entryType", item.entryType());
            summary.put("score", item.score());
            if (item.entryType() != null && item.entryType().startsWith("CARD_")
                && item.content() != null && !item.content().isBlank()) {
                try {
                    summary.put("meta", objectMapper.readValue(item.content(), Map.class));
                } catch (Exception ignored) {
                    summary.put("meta", Map.of("raw", item.content()));
                }
            }
            return summary;
        }).toList();
        return toJson(summaries);
    }
}
