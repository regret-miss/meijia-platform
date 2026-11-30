package org.ruoyi.nail.reception.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.utils.StringUtils;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.customer.domain.NailChannelUser;
import org.ruoyi.nail.customer.mapper.NailChannelUserMapper;
import org.ruoyi.nail.reception.channel.ChannelAdapterRouter;
import org.ruoyi.nail.reception.channel.ChannelOutboundMessage;
import org.ruoyi.nail.reception.channel.OutboundSendGuard;
import org.ruoyi.nail.reception.channel.SendResult;
import org.ruoyi.nail.reception.domain.NailChannelMessage;
import org.ruoyi.nail.reception.domain.NailConversation;
import org.ruoyi.nail.reception.domain.NailHandoffTask;
import org.ruoyi.nail.reception.domain.NailConversationTransition;
import org.ruoyi.nail.reception.domain.ReceptionConversationStatus;
import org.ruoyi.nail.reception.dto.ChannelMessageVo;
import org.ruoyi.nail.reception.dto.ConversationQuery;
import org.ruoyi.nail.reception.dto.ConversationVo;
import org.ruoyi.nail.reception.dto.HandoffTaskQuery;
import org.ruoyi.nail.reception.dto.HandoffTaskVo;
import org.ruoyi.nail.reception.mapper.NailChannelMessageMapper;
import org.ruoyi.nail.reception.mapper.NailConversationMapper;
import org.ruoyi.nail.reception.mapper.NailHandoffTaskMapper;
import org.ruoyi.nail.reception.mapper.NailConversationTransitionMapper;
import org.ruoyi.nail.reception.lock.ReceptionConversationLockExecutor;
import org.ruoyi.nail.shared.NailConstants;
import org.ruoyi.nail.shared.NailPageQueries;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;
import org.ruoyi.nail.shared.request.NailRequestIds;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ReceptionInboxService {

    /** 列表缺省页大小兜底：pageSize 缺省时回落 20 条（与前端分页默认一致），避免 PageQuery 默认的"查全部"。 */
    private static final int DEFAULT_PAGE_SIZE = 20;

    private final NailConversationMapper conversationMapper;
    private final NailChannelUserMapper channelUserMapper;
    private final NailChannelMessageMapper messageMapper;
    private final NailHandoffTaskMapper handoffMapper;
    private final NailConversationTransitionMapper transitionMapper;
    private final ManualReplyPersistence manualReplyPersistence;
    private final ChannelAdapterRouter adapterRouter;
    private final TenantFeatureGuard featureGuard;
    private final NailOperatorProvider operatorProvider;
    private final ReceptionConversationLockExecutor lockExecutor;
    private final List<OutboundSendGuard> outboundGuards;

    public TableDataInfo<ConversationVo> listConversations(ConversationQuery query, PageQuery pageQuery) {
        String tenantId = requireReception();
        Page<NailConversation> page = conversationMapper.selectPage(
            NailPageQueries.withDefaultSize(pageQuery, DEFAULT_PAGE_SIZE).build(),
            Wrappers.<NailConversation>lambdaQuery()
                .eq(NailConversation::getTenantId, tenantId)
                .eq(StringUtils.isNotBlank(query.getStatus()), NailConversation::getStatus, query.getStatus())
                .eq(StringUtils.isNotBlank(query.getChannelCode()), NailConversation::getChannelCode,
                    query.getChannelCode())
                .orderByDesc(NailConversation::getLastMessageTime));
        List<Long> channelUserIds = page.getRecords().stream()
            .map(NailConversation::getChannelUserId).distinct().toList();
        Map<Long, NailChannelUser> channelUsers = channelUserIds.isEmpty() ? Map.of()
            : channelUserMapper.selectByIds(channelUserIds).stream()
                .collect(Collectors.toMap(NailChannelUser::getId, Function.identity()));
        return TableDataInfo.build(page.convert(item -> conversationVo(item,
            channelUsers.get(item.getChannelUserId()))));
    }

    public ConversationVo getConversation(Long conversationId) {
        NailConversation conversation = requireConversation(requireReception(), conversationId);
        return conversationVo(conversation, channelUserMapper.selectById(conversation.getChannelUserId()));
    }

    public List<ChannelMessageVo> timeline(Long conversationId) {
        String tenantId = requireReception();
        requireConversation(tenantId, conversationId);
        return messageMapper.selectList(Wrappers.<NailChannelMessage>lambdaQuery()
                .eq(NailChannelMessage::getTenantId, tenantId)
                .eq(NailChannelMessage::getConversationId, conversationId)
                .orderByAsc(NailChannelMessage::getCreateTime).orderByAsc(NailChannelMessage::getId))
            .stream().map(ReceptionInboxService::messageVo).toList();
    }

    public ChannelMessageVo reply(Long conversationId, Long inboundMessageId, String requestId, String content) {
        String tenantId = requireReception();
        ManualReplyDelivery delivery = manualReplyPersistence.prepare(tenantId, conversationId,
            inboundMessageId, requestId, content);
        if ("SENT".equals(delivery.processedStatus())) {
            return messageVo(manualReplyPersistence.requireMessage(tenantId, delivery.messageId()));
        }
        // 渠道级外呼守卫（如企微 48h 会话窗口）：发送前预检，给出友好原因而不是让店员撞企微原始错误码
        Date now = new Date();
        for (OutboundSendGuard guard : outboundGuards) {
            String rejected = guard.rejectionReason(tenantId, delivery.channelCode(),
                delivery.externalUserId(), now);
            if (rejected != null) {
                manualReplyPersistence.fail(tenantId, delivery.messageId(), rejected);
                throw new NailBusinessException(NailErrorCode.RECEPTION_SEND_FAILED,
                    "会话窗口已过期，客户超过 48 小时未发言，暂时无法主动发送消息");
            }
        }
        SendResult result = adapterRouter.require(delivery.channelCode()).send(
            new ChannelOutboundMessage(delivery.messageId(), tenantId, delivery.externalUserId(), "TEXT",
                delivery.content(), delivery.requestId()));
        if (!result.success()) {
            manualReplyPersistence.fail(tenantId, delivery.messageId(), safeFailure(result.failureReason()));
            throw new NailBusinessException(NailErrorCode.RECEPTION_SEND_FAILED);
        }
        return messageVo(manualReplyPersistence.complete(tenantId, delivery.messageId(),
            conversationId, result.externalMessageId()));
    }

    public TableDataInfo<HandoffTaskVo> listHandoffs(HandoffTaskQuery query, PageQuery pageQuery) {
        String tenantId = requireReception();
        Page<NailHandoffTask> page = handoffMapper.selectPage(
            NailPageQueries.withDefaultSize(pageQuery, DEFAULT_PAGE_SIZE).build(),
            Wrappers.<NailHandoffTask>lambdaQuery()
                .eq(NailHandoffTask::getTenantId, tenantId)
                .eq(StringUtils.isNotBlank(query.getStatus()), NailHandoffTask::getStatus, query.getStatus())
                .eq(StringUtils.isNotBlank(query.getTriggerType()), NailHandoffTask::getTriggerType,
                    query.getTriggerType())
                .eq(query.getAssigneeId() != null, NailHandoffTask::getAssigneeId, query.getAssigneeId())
                .orderByAsc(NailHandoffTask::getStatus).orderByDesc(NailHandoffTask::getCreateTime));
        return TableDataInfo.build(page.convert(ReceptionInboxService::handoffVo));
    }

    public HandoffTaskVo getHandoff(Long taskId) {
        return handoffVo(requireHandoff(requireReception(), taskId));
    }

    @Transactional(rollbackFor = Exception.class)
    public HandoffTaskVo assign(Long taskId, String requestId, Long assigneeId) {
        String tenantId = requireReception();
        String validRequestId = NailRequestIds.requireValid(requestId);
        String requestHash = ReceptionHashes.sha256("START_HANDOFF", String.valueOf(taskId),
            String.valueOf(assigneeId));
        return lockExecutor.execute(handoffLockKey(tenantId, taskId),
            () -> assignLocked(tenantId, taskId, validRequestId, requestHash, assigneeId));
    }

    private HandoffTaskVo assignLocked(String tenantId, Long taskId, String validRequestId,
                                       String requestHash, Long assigneeId) {
        if (isTransitionReplay(tenantId, validRequestId, requestHash)) {
            return handoffVo(requireHandoff(tenantId, taskId));
        }
        NailHandoffTask task = requireHandoff(tenantId, taskId);
        if ("RESOLVED".equals(task.getStatus()) || "CANCELLED".equals(task.getStatus())) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_HANDOFF_STATE_INVALID);
        }
        if ("ASSIGNED".equals(task.getStatus()) && assigneeId.equals(task.getAssigneeId())) {
            NailConversation conversation = requireConversation(tenantId, task.getConversationId());
            recordTransition(tenantId, conversation.getId(), taskId, validRequestId, requestHash,
                "START_HANDOFF", conversation.getStatus(), conversation.getStatus(), "重复认领保持原状态");
            return handoffVo(task);
        }
        int changed = handoffMapper.update(null, Wrappers.<NailHandoffTask>lambdaUpdate()
            .eq(NailHandoffTask::getTenantId, tenantId).eq(NailHandoffTask::getId, taskId)
            .in(NailHandoffTask::getStatus, "OPEN", "ASSIGNED")
            .set(NailHandoffTask::getStatus, "ASSIGNED").set(NailHandoffTask::getAssigneeId, assigneeId)
            .set(NailHandoffTask::getAssignedTime, new Date())
            .set(NailHandoffTask::getUpdateTime, new Date()));
        if (changed != 1) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_HANDOFF_STATE_INVALID);
        }
        NailConversation conversation = requireConversation(tenantId, task.getConversationId());
        String fromStatus = conversation.getStatus();
        conversationMapper.update(null, Wrappers.<NailConversation>lambdaUpdate()
            .eq(NailConversation::getTenantId, tenantId).eq(NailConversation::getId, conversation.getId())
            .eq(NailConversation::getStatus, ReceptionConversationStatus.HANDOFF)
            .set(NailConversation::getStatus, ReceptionConversationStatus.MANUAL_ACTIVE)
            .set(NailConversation::getUpdateTime, new Date()));
        recordTransition(tenantId, conversation.getId(), taskId, validRequestId, requestHash,
            "START_HANDOFF", fromStatus, ReceptionConversationStatus.MANUAL_ACTIVE,
            "人工已认领接管任务");
        return handoffVo(requireHandoff(tenantId, taskId));
    }

    @Transactional(rollbackFor = Exception.class)
    public HandoffTaskVo resolve(Long taskId, String requestId, String note) {
        String tenantId = requireReception();
        String validRequestId = NailRequestIds.requireValid(requestId);
        String requestHash = ReceptionHashes.sha256("RESOLVE_HANDOFF", String.valueOf(taskId), note.trim());
        return lockExecutor.execute(handoffLockKey(tenantId, taskId),
            () -> resolveLocked(tenantId, taskId, validRequestId, requestHash, note.trim()));
    }

    private HandoffTaskVo resolveLocked(String tenantId, Long taskId, String validRequestId,
                                        String requestHash, String note) {
        if (isTransitionReplay(tenantId, validRequestId, requestHash)) {
            return handoffVo(requireHandoff(tenantId, taskId));
        }
        NailHandoffTask task = requireHandoff(tenantId, taskId);
        if ("RESOLVED".equals(task.getStatus())) {
            if (note.equals(task.getResolutionNote())) {
                NailConversation conversation = requireConversation(tenantId, task.getConversationId());
                recordTransition(tenantId, conversation.getId(), taskId, validRequestId, requestHash,
                    "RESOLVE_HANDOFF", conversation.getStatus(), conversation.getStatus(), "重复完成保持原状态");
                return handoffVo(task);
            }
            throw new NailBusinessException(NailErrorCode.RECEPTION_HANDOFF_STATE_INVALID);
        }
        Date now = new Date();
        int changed = handoffMapper.update(null, Wrappers.<NailHandoffTask>lambdaUpdate()
            .eq(NailHandoffTask::getTenantId, tenantId).eq(NailHandoffTask::getId, taskId)
            .in(NailHandoffTask::getStatus, "OPEN", "ASSIGNED")
            .set(NailHandoffTask::getStatus, "RESOLVED")
            .set(NailHandoffTask::getResolvedBy, operatorProvider.currentUserId())
            .set(NailHandoffTask::getResolvedTime, now)
            .set(NailHandoffTask::getResolutionNote, note)
            .set(NailHandoffTask::getCloseReason, note)
            .set(NailHandoffTask::getUpdateTime, now));
        if (changed != 1) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_HANDOFF_STATE_INVALID);
        }
        NailConversation conversation = requireConversation(tenantId, task.getConversationId());
        String fromStatus = conversation.getStatus();
        conversationMapper.update(null, Wrappers.<NailConversation>lambdaUpdate()
            .eq(NailConversation::getTenantId, tenantId).eq(NailConversation::getId, task.getConversationId())
            .eq(NailConversation::getHandoffTaskId, taskId)
            .set(NailConversation::getStatus, ReceptionConversationStatus.MANUAL_ACTIVE)
            .set(NailConversation::getHandoffTaskId, null)
            .setSql("unresolved_count = GREATEST(unresolved_count - 1, 0)")
            .set(NailConversation::getUpdateTime, now));
        recordTransition(tenantId, conversation.getId(), taskId, validRequestId, requestHash,
            "RESOLVE_HANDOFF", fromStatus, ReceptionConversationStatus.MANUAL_ACTIVE, note);
        return handoffVo(requireHandoff(tenantId, taskId));
    }

    @Transactional(rollbackFor = Exception.class)
    public ConversationVo resumeAi(Long conversationId, String requestId, String reason) {
        return changeConversationState(conversationId, requestId, reason, "RESUME_AI",
            null, ReceptionConversationStatus.AI_ACTIVE);
    }

    @Transactional(rollbackFor = Exception.class)
    public ConversationVo closeConversation(Long conversationId, String requestId, String reason) {
        return changeConversationState(conversationId, requestId, reason, "CLOSE_CONVERSATION",
            null, ReceptionConversationStatus.CLOSED);
    }

    private ConversationVo changeConversationState(Long conversationId, String requestId, String reason,
                                                   String action, String expectedStatus, String targetStatus) {
        String tenantId = requireReception();
        String validRequestId = NailRequestIds.requireValid(requestId);
        String normalizedReason = reason.trim();
        String requestHash = ReceptionHashes.sha256(action, String.valueOf(conversationId), normalizedReason);
        return lockExecutor.execute(conversationLockKey(tenantId, conversationId),
            () -> changeConversationStateLocked(tenantId, conversationId, validRequestId, normalizedReason,
                requestHash, action, expectedStatus, targetStatus));
    }

    private ConversationVo changeConversationStateLocked(String tenantId, Long conversationId,
                                                          String validRequestId, String normalizedReason,
                                                          String requestHash, String action,
                                                          String expectedStatus, String targetStatus) {
        if (isTransitionReplay(tenantId, validRequestId, requestHash)) {
            NailConversation replay = requireConversation(tenantId, conversationId);
            return conversationVo(replay, channelUserMapper.selectById(replay.getChannelUserId()));
        }
        NailConversation conversation = requireConversation(tenantId, conversationId);
        boolean resumingAi = "RESUME_AI".equals(action);
        if (ReceptionConversationStatus.CLOSED.equals(conversation.getStatus())
            || (resumingAi && !ReceptionConversationStatus.HANDOFF.equals(conversation.getStatus())
                && !ReceptionConversationStatus.MANUAL_ACTIVE.equals(conversation.getStatus()))
            || (expectedStatus != null && (!expectedStatus.equals(conversation.getStatus())
                || conversation.getHandoffTaskId() != null))) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_CONVERSATION_STATE_INVALID);
        }
        Date now = new Date();
        var update = Wrappers.<NailConversation>lambdaUpdate()
            .eq(NailConversation::getTenantId, tenantId).eq(NailConversation::getId, conversationId)
            .eq(NailConversation::getStatus, conversation.getStatus())
            .set(NailConversation::getStatus, targetStatus)
            .set(NailConversation::getHandoffTaskId, null)
            .set(resumingAi, NailConversation::getUnresolvedCount, 0)
            .set(NailConversation::getUpdateTime, now);
        if (conversationMapper.update(null, update) != 1) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_CONVERSATION_STATE_INVALID);
        }
        if (conversation.getHandoffTaskId() != null) {
            if (ReceptionConversationStatus.CLOSED.equals(targetStatus)) {
                handoffMapper.update(null, Wrappers.<NailHandoffTask>lambdaUpdate()
                    .eq(NailHandoffTask::getTenantId, tenantId)
                    .eq(NailHandoffTask::getId, conversation.getHandoffTaskId())
                    .in(NailHandoffTask::getStatus, "OPEN", "ASSIGNED")
                    .set(NailHandoffTask::getStatus, "CANCELLED")
                    .set(NailHandoffTask::getCloseReason, normalizedReason)
                    .set(NailHandoffTask::getUpdateTime, now));
            } else if (resumingAi) {
                // 店员在会话页一键恢复 AI 时，同步自动结案关联的未关闭人工工单，避免状态机卡死
                handoffMapper.update(null, Wrappers.<NailHandoffTask>lambdaUpdate()
                    .eq(NailHandoffTask::getTenantId, tenantId)
                    .eq(NailHandoffTask::getId, conversation.getHandoffTaskId())
                    .in(NailHandoffTask::getStatus, "OPEN", "ASSIGNED")
                    .set(NailHandoffTask::getStatus, "RESOLVED")
                    .set(NailHandoffTask::getResolvedBy, operatorProvider.currentUserId())
                    .set(NailHandoffTask::getResolvedTime, now)
                    .set(NailHandoffTask::getResolutionNote, normalizedReason)
                    .set(NailHandoffTask::getCloseReason, normalizedReason)
                    .set(NailHandoffTask::getUpdateTime, now));
            }
        }
        recordTransition(tenantId, conversationId, conversation.getHandoffTaskId(), validRequestId,
            requestHash, action, conversation.getStatus(), targetStatus, normalizedReason);
        NailConversation updated = requireConversation(tenantId, conversationId);
        return conversationVo(updated, channelUserMapper.selectById(updated.getChannelUserId()));
    }

    private static String handoffLockKey(String tenantId, Long taskId) {
        return "nail:reception:handoff:" + tenantId + ":" + taskId;
    }

    private static String conversationLockKey(String tenantId, Long conversationId) {
        return "nail:reception:state:" + tenantId + ":" + conversationId;
    }

    private NailConversation requireConversation(String tenantId, Long conversationId) {
        NailConversation conversation = conversationMapper.selectOne(Wrappers.<NailConversation>lambdaQuery()
            .eq(NailConversation::getTenantId, tenantId).eq(NailConversation::getId, conversationId)
            .last("limit 1"), false);
        if (conversation == null) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_CONVERSATION_NOT_FOUND);
        }
        return conversation;
    }

    private NailHandoffTask requireHandoff(String tenantId, Long taskId) {
        NailHandoffTask task = handoffMapper.selectOne(Wrappers.<NailHandoffTask>lambdaQuery()
            .eq(NailHandoffTask::getTenantId, tenantId).eq(NailHandoffTask::getId, taskId)
            .last("limit 1"), false);
        if (task == null) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_HANDOFF_NOT_FOUND);
        }
        return task;
    }

    private String requireReception() {
        return featureGuard.requireFeature(NailConstants.FEATURE_RECEPTION);
    }

    private boolean isTransitionReplay(String tenantId, String requestId, String requestHash) {
        NailConversationTransition existing = transitionMapper.selectOne(
            Wrappers.<NailConversationTransition>lambdaQuery()
                .eq(NailConversationTransition::getTenantId, tenantId)
                .eq(NailConversationTransition::getRequestId, requestId).last("limit 1"), false);
        if (existing == null) {
            return false;
        }
        if (!requestHash.equals(existing.getRequestHash())) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_REQUEST_CONFLICT);
        }
        return true;
    }

    private void recordTransition(String tenantId, Long conversationId, Long taskId, String requestId,
                                  String requestHash, String action, String fromStatus, String toStatus,
                                  String reason) {
        NailConversationTransition transition = new NailConversationTransition();
        transition.setTenantId(tenantId);
        transition.setConversationId(conversationId);
        transition.setHandoffTaskId(taskId);
        transition.setRequestId(requestId);
        transition.setRequestHash(requestHash);
        transition.setAction(action);
        transition.setFromStatus(fromStatus);
        transition.setToStatus(toStatus);
        transition.setOperatorId(operatorProvider.currentUserId());
        transition.setReason(reason);
        transitionMapper.insert(transition);
    }

    private static ConversationVo conversationVo(NailConversation item, NailChannelUser channelUser) {
        return ConversationVo.builder().id(item.getId()).channelUserId(item.getChannelUserId())
            .externalUserId(channelUser == null ? "" : channelUser.getExternalUserId())
            .nickname(channelUser == null ? "" : channelUser.getNickname())
            .channelCode(item.getChannelCode()).status(item.getStatus()).lastMessageTime(item.getLastMessageTime())
            .lastResponseTime(item.getLastResponseTime()).unresolvedCount(item.getUnresolvedCount())
            .handoffTaskId(item.getHandoffTaskId()).createTime(item.getCreateTime())
            .updateTime(item.getUpdateTime()).build();
    }

    private static ChannelMessageVo messageVo(NailChannelMessage item) {
        return ChannelMessageVo.builder().id(item.getId()).conversationId(item.getConversationId())
            .replyToMessageId(item.getReplyToMessageId()).direction(item.getDirection())
            .messageType(item.getMessageType()).content(item.getContent())
            .processedStatus(item.getProcessedStatus()).receivedTime(item.getReceivedTime())
            .sentTime(item.getSentTime()).failureReason(item.getFailureReason())
            .createTime(item.getCreateTime())
            .evidenceSummary("OUTBOUND".equals(item.getDirection()) ? item.getRawPayload() : null)
            .build();
    }

    private static HandoffTaskVo handoffVo(NailHandoffTask item) {
        return HandoffTaskVo.builder().id(item.getId()).conversationId(item.getConversationId())
            .customerId(item.getCustomerId()).sourceMessageId(item.getSourceMessageId())
            .triggerType(item.getTriggerType()).reason(item.getReason()).summaryJson(item.getSummaryJson())
            .recentMessagesJson(item.getRecentMessagesJson()).toolsJson(item.getToolsJson())
            .status(item.getStatus()).assigneeId(item.getAssigneeId()).resolvedBy(item.getResolvedBy())
            .firstResponseDeadline(item.getFirstResponseDeadline()).assignedTime(item.getAssignedTime())
            .escalationLevel(item.getEscalationLevel()).escalatedTime(item.getEscalatedTime())
            .resolvedTime(item.getResolvedTime()).resolutionNote(item.getResolutionNote())
            .closeReason(item.getCloseReason())
            .createTime(item.getCreateTime()).updateTime(item.getUpdateTime()).build();
    }

    private static String safeFailure(String raw) {
        if (raw == null || raw.isBlank()) {
            return "渠道发送失败";
        }
        String sanitized = raw
            .replaceAll("(?i)(token|authorization|secret|api[-_ ]?key)\\s*[:=]\\s*\\S+", "$1=[REDACTED]")
            .replaceAll("https?://\\S+", "[URL_REDACTED]");
        return sanitized.length() <= 500 ? sanitized : sanitized.substring(0, 500);
    }
}
