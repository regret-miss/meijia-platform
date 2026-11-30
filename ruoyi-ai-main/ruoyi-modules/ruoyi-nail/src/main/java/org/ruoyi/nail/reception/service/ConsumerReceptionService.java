package org.ruoyi.nail.reception.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.consumer.domain.ConsumerAccount;
import org.ruoyi.nail.consumer.service.ConsumerIdentityService;
import org.ruoyi.nail.customer.domain.ChannelContactStatus;
import org.ruoyi.nail.customer.domain.NailChannelUser;
import org.ruoyi.nail.customer.mapper.NailChannelUserMapper;
import org.ruoyi.nail.reception.ai.ReceptionContextAssembler;
import org.ruoyi.nail.reception.channel.ChannelMessage;
import org.ruoyi.nail.reception.channel.MiniAppChannelAdapter;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.domain.NailChannelMessage;
import org.ruoyi.nail.reception.domain.NailConversation;
import org.ruoyi.nail.reception.domain.NailHandoffTask;
import org.ruoyi.nail.reception.domain.NailReceptionFeedback;
import org.ruoyi.nail.reception.domain.ReceptionConversationStatus;
import org.ruoyi.nail.reception.dto.ChannelMessageVo;
import org.ruoyi.nail.reception.dto.ConversationVo;
import org.ruoyi.nail.reception.lock.ReceptionConversationLockExecutor;
import org.ruoyi.nail.reception.mapper.NailChannelMessageMapper;
import org.ruoyi.nail.reception.mapper.NailConversationMapper;
import org.ruoyi.nail.reception.mapper.NailHandoffTaskMapper;
import org.ruoyi.nail.reception.mapper.NailReceptionFeedbackMapper;
import org.ruoyi.nail.reception.mapper.ReceptionRunMapper;
import org.ruoyi.nail.reception.observability.ReceptionMetrics;
import org.ruoyi.nail.reception.runtime.ReceptionRun;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.List;
import java.util.UUID;

/**
 * 消费者端（UniApp 小程序 / H5）24 小时 AI 客服会话服务。
 *
 * <p>核心职责：</p>
 * <ul>
 *   <li>将登录的 {@code consumerId} 映射为 {@code MINI_APP} 渠道下的 {@link NailChannelUser} 与 {@link NailConversation}；</li>
 *   <li>消费者发送消息时，在会话分布式锁内直接驱动 {@link ReceptionProcessingService} 完成 AI 决策（查价、查档期、查门店、查知识库、查订单与制作物流进度）并同步返回回复，零轮询延迟；</li>
 *   <li>支持消费者一键申请转人工（创建 {@link NailHandoffTask} 并切换为 {@code HANDOFF} 状态，后台「接待收件箱」即时响铃接管），以及在人工解决后一键切回 24h AI 模式；</li>
 *   <li>下发微信生态多渠道配置（企业微信 KF 客服链接 {@code corpId/url}、微信公众号名称与关注引导），实现应用内 AI + 微信客服 + 公众号三端协同。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ConsumerReceptionService {

    public static final String CHANNEL_CODE = MiniAppChannelAdapter.CHANNEL_CODE;
    private static final List<String> QUICK_QUESTIONS = List.of(
        "查询我的订单与物流进度",
        "穿戴甲多少钱？有什么优惠？",
        "查看我的手部档案与推荐尺码",
        "定制穿戴甲多久可以发货？",
        "近期有哪些可预约到店档期？",
        "门店地址与营业时间"
    );

    private final NailChannelUserMapper channelUserMapper;
    private final NailConversationMapper conversationMapper;
    private final NailChannelMessageMapper messageMapper;
    private final NailHandoffTaskMapper handoffMapper;
    private final ReceptionInboxPersistence inboxPersistence;
    private final ReceptionProcessingService processingService;
    private final ReceptionConversationLockExecutor conversationLock;
    private final ConsumerIdentityService consumerIdentities;
    private final ReceptionProperties properties;
    private final ObjectProvider<ReceptionRunMapper> runMapperProvider;
    private final ObjectProvider<NailReceptionFeedbackMapper> feedbackMapperProvider;
    private final ObjectProvider<ReceptionMetrics> metricsProvider;

    public record ExternalChannelsConfig(
        boolean wecomEnabled,
        String wecomCorpId,
        String wecomKfUrl,
        boolean wechatMpEnabled,
        String wechatMpAccountName,
        String wechatMpFollowUrl
    ) {}

    public record SupportSessionView(
        ConversationVo conversation,
        List<ChannelMessageVo> messages,
        List<String> quickQuestions,
        ExternalChannelsConfig externalChannels
    ) {}

    public record SupportSendResult(
        ConversationVo conversation,
        ChannelMessageVo inbound,
        ChannelMessageVo reply
    ) {}

    public record MessageFeedbackResult(
        Long messageId,
        boolean helpful,
        boolean recorded
    ) {}

    /**
     * 获取或初始化当前消费者的 24h AI 客服会话及历史消息。
     */
    public SupportSessionView getOrInitSession(String tenantId, Long consumerId) {
        return TenantHelper.dynamic(tenantId, () -> {
            NailChannelUser channelUser = ensureChannelUser(tenantId, consumerId);
            NailConversation conversation = ensureConversation(tenantId, channelUser);
            List<ChannelMessageVo> messages = listMessages(tenantId, conversation.getId(), 0L, 100);
            return new SupportSessionView(
                toConversationVo(conversation, channelUser),
                messages,
                QUICK_QUESTIONS,
                buildExternalConfig()
            );
        });
    }

    /**
     * 增量拉取会话消息（用于转人工后等待店员在后台「接待收件箱」回复时的轮询）。
     */
    public List<ChannelMessageVo> pollMessages(String tenantId, Long consumerId, long afterMessageId, int limit) {
        return TenantHelper.dynamic(tenantId, () -> {
            NailChannelUser channelUser = ensureChannelUser(tenantId, consumerId);
            NailConversation conversation = ensureConversation(tenantId, channelUser);
            return listMessages(tenantId, conversation.getId(), afterMessageId, limit);
        });
    }

    /**
     * 消费者发送客服消息：落库入站消息 → 同步执行 AI 接待引擎 → 返回入站消息与 AI 回复（若处于人工接管态则入队等待店员回复）。
     */
    public SupportSendResult sendMessage(String tenantId, Long consumerId, String clientMessageId,
                                         String content, Long orderId) {
        String trimmed = content == null ? "" : content.trim();
        if (trimmed.isEmpty() || trimmed.length() > 2000) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_INPUT_INVALID, "消息内容不能为空且不超过 2000 字");
        }
        String enrichedContent = (orderId != null && orderId > 0 && !trimmed.toUpperCase().contains("NO" + orderId))
            ? "[咨询关联订单 NO" + orderId + "] " + trimmed
            : trimmed;
        String externalUserId = externalUserIdOf(consumerId);
        String extMsgId = (clientMessageId == null || clientMessageId.isBlank())
            ? "app-" + UUID.randomUUID()
            : "app-" + consumerId + "-" + clientMessageId.trim();

        return TenantHelper.dynamic(tenantId, () -> {
            NailChannelUser channelUser = ensureChannelUser(tenantId, consumerId);
            String rawPayload = orderId != null && orderId > 0
                ? "{\"channel\":\"MINI_APP\",\"orderId\":" + orderId + "}"
                : "{\"channel\":\"MINI_APP\"}";
            ChannelMessage channelMsg = new ChannelMessage(
                extMsgId,
                externalUserId,
                channelUser.getNickname(),
                "TEXT",
                enrichedContent,
                rawPayload,
                new Date()
            );
            AcceptedInbound accepted = inboxPersistence.persistInbound(tenantId, CHANNEL_CODE, channelMsg);
            Long inboundId = accepted.messageId();

            String lockIdentity = ReceptionHashes.sha256(tenantId, CHANNEL_CODE, externalUserId);
            conversationLock.execute("nail:reception:conversation:" + lockIdentity, () -> {
                processSynchronously(tenantId, inboundId);
                return null;
            });

            NailConversation conversation = ensureConversation(tenantId, channelUser);
            NailChannelMessage inboundRow = messageMapper.selectById(inboundId);
            NailChannelMessage replyRow = messageMapper.selectOne(Wrappers.<NailChannelMessage>lambdaQuery()
                .eq(NailChannelMessage::getTenantId, tenantId)
                .eq(NailChannelMessage::getDirection, "OUTBOUND")
                .eq(NailChannelMessage::getReplyToMessageId, inboundId)
                .last("limit 1"), false);

            return new SupportSendResult(
                toConversationVo(conversation, channelUser),
                inboundRow == null ? null : toMessageVo(inboundRow),
                replyRow == null ? null : toMessageVo(replyRow)
            );
        });
    }

    /**
     * 消费者主动点击「转人工客服」。
     */
    @Transactional(rollbackFor = Exception.class)
    public SupportSessionView requestHumanHandoff(String tenantId, Long consumerId, String reason) {
        return TenantHelper.dynamic(tenantId, () -> {
            NailChannelUser channelUser = ensureChannelUser(tenantId, consumerId);
            NailConversation conversation = ensureConversation(tenantId, channelUser);
            String note = (reason == null || reason.isBlank()) ? "消费者在小程序内主动点击转人工客服" : reason.trim();
            if (!ReceptionConversationStatus.HANDOFF.equals(conversation.getStatus())
                && !ReceptionConversationStatus.MANUAL_ACTIVE.equals(conversation.getStatus())) {
                Date now = new Date();
                NailHandoffTask task = new NailHandoffTask();
                task.setTenantId(tenantId);
                task.setConversationId(conversation.getId());
                task.setCustomerId(null);
                task.setSourceMessageId(null);
                task.setRequestId("consumer-handoff-" + conversation.getId() + "-" + System.currentTimeMillis());
                task.setRequestHash(ReceptionHashes.sha256("CONSUMER_HANDOFF", note));
                task.setTriggerType("CONSUMER_REQUEST");
                task.setReason(note);
                task.setSummaryJson("{\"source\":\"MINI_APP\",\"consumerId\":" + consumerId + "}");
                task.setRecentMessagesJson("[]");
                task.setToolsJson("[]");
                task.setStatus("OPEN");
                task.setFirstResponseDeadline(Date.from(now.toInstant().plus(properties.getHandoffFirstResponseSla())));
                task.setEscalationLevel(0);
                task.setResolutionNote("");
                task.setCloseReason("");
                handoffMapper.insert(task);

                conversationMapper.update(null, Wrappers.<NailConversation>lambdaUpdate()
                    .eq(NailConversation::getTenantId, tenantId)
                    .eq(NailConversation::getId, conversation.getId())
                    .set(NailConversation::getStatus, ReceptionConversationStatus.HANDOFF)
                    .set(NailConversation::getHandoffTaskId, task.getId())
                    .set(NailConversation::getLastMessageTime, now)
                    .set(NailConversation::getUpdateTime, now));

                // 写入一条系统提示出站消息告知客户已转人工
                NailChannelMessage notice = new NailChannelMessage();
                notice.setTenantId(tenantId);
                notice.setChannelCode(CHANNEL_CODE);
                notice.setExternalMessageId("handoff-notice-" + task.getId());
                notice.setExternalUserId(channelUser.getExternalUserId());
                notice.setSenderNickname("");
                notice.setChannelUserId(channelUser.getId());
                notice.setConversationId(conversation.getId());
                notice.setDirection("OUTBOUND");
                notice.setMessageType("TEXT");
                notice.setContent("已为您呼叫专属人工店员（工单号 #" + task.getId() + "），店员将在工作台直接回复您。夜间或非忙时您也可以随时点击右上角「恢复 AI 助手」继续 24 小时自助查询。");
                notice.setReceivedTime(now);
                notice.setSentTime(now);
                notice.setProcessedTime(now);
                notice.setProcessedStatus("SENT");
                notice.setRequestId("handoff-msg-" + task.getId());
                notice.setRequestHash(ReceptionHashes.sha256(notice.getContent()));
                notice.setAttemptCount(0);
                notice.setMaxAttempts(1);
                notice.setFailureReason("");
                messageMapper.insert(notice);
            }
            return getOrInitSession(tenantId, consumerId);
        });
    }

    /**
     * 消费者主动切回 24 小时 AI 智能接待模式。
     */
    @Transactional(rollbackFor = Exception.class)
    public SupportSessionView resumeAiMode(String tenantId, Long consumerId) {
        return TenantHelper.dynamic(tenantId, () -> {
            NailChannelUser channelUser = ensureChannelUser(tenantId, consumerId);
            NailConversation conversation = ensureConversation(tenantId, channelUser);
            Date now = new Date();
            if (conversation.getHandoffTaskId() != null) {
                handoffMapper.update(null, Wrappers.<NailHandoffTask>lambdaUpdate()
                    .eq(NailHandoffTask::getTenantId, tenantId)
                    .eq(NailHandoffTask::getId, conversation.getHandoffTaskId())
                    .in(NailHandoffTask::getStatus, "OPEN", "ASSIGNED")
                    .set(NailHandoffTask::getStatus, "RESOLVED")
                    .set(NailHandoffTask::getResolutionNote, "消费者主动恢复 24h AI 接待")
                    .set(NailHandoffTask::getCloseReason, "消费者主动恢复 24h AI 接待")
                    .set(NailHandoffTask::getResolvedTime, now)
                    .set(NailHandoffTask::getUpdateTime, now));
            }
            conversationMapper.update(null, Wrappers.<NailConversation>lambdaUpdate()
                .eq(NailConversation::getTenantId, tenantId)
                .eq(NailConversation::getId, conversation.getId())
                .set(NailConversation::getStatus, ReceptionConversationStatus.AI_ACTIVE)
                .set(NailConversation::getHandoffTaskId, null)
                .set(NailConversation::getUpdateTime, now));
            return getOrInitSession(tenantId, consumerId);
        });
    }

    /**
     * 消费者对单条 AI 回答提交赞/踩反馈，直连后台接待质量反馈与回归闭环。
     */
    @Transactional(rollbackFor = Exception.class)
    public MessageFeedbackResult submitMessageFeedback(String tenantId, Long consumerId, Long messageId,
                                                       boolean helpful, String note) {
        if (messageId == null || messageId <= 0) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_INPUT_INVALID, "消息编号无效");
        }
        return TenantHelper.dynamic(tenantId, () -> {
            NailChannelUser channelUser = ensureChannelUser(tenantId, consumerId);
            NailConversation conversation = ensureConversation(tenantId, channelUser);
            NailChannelMessage outbound = messageMapper.selectOne(Wrappers.<NailChannelMessage>lambdaQuery()
                .eq(NailChannelMessage::getTenantId, tenantId)
                .eq(NailChannelMessage::getConversationId, conversation.getId())
                .eq(NailChannelMessage::getId, messageId)
                .eq(NailChannelMessage::getDirection, "OUTBOUND")
                .last("limit 1"), false);
            if (outbound == null) {
                throw new NailBusinessException(NailErrorCode.RECEPTION_MESSAGE_NOT_FOUND, "未找到对应的客服回复");
            }
            ReceptionMetrics metrics = metricsProvider == null ? null : metricsProvider.getIfAvailable();
            if (metrics != null) {
                metrics.event(helpful ? "consumer_feedback_helpful" : "consumer_feedback_unhelpful", tenantId);
            }
            NailReceptionFeedbackMapper fbMapper = feedbackMapperProvider == null
                ? null : feedbackMapperProvider.getIfAvailable();
            ReceptionRunMapper runMapper = runMapperProvider == null
                ? null : runMapperProvider.getIfAvailable();
            if (fbMapper == null || runMapper == null || outbound.getReplyToMessageId() == null) {
                return new MessageFeedbackResult(messageId, helpful, false);
            }
            ReceptionRun run = runMapper.selectOne(Wrappers.<ReceptionRun>lambdaQuery()
                .eq(ReceptionRun::getTenantId, tenantId)
                .eq(ReceptionRun::getInboundMessageId, outbound.getReplyToMessageId())
                .last("limit 1"), false);
            if (run == null) {
                return new MessageFeedbackResult(messageId, helpful, false);
            }
            String requestId = "consumer-fb-" + consumerId + "-" + messageId;
            NailReceptionFeedback existing = fbMapper.selectOne(Wrappers.<NailReceptionFeedback>lambdaQuery()
                .eq(NailReceptionFeedback::getTenantId, tenantId)
                .eq(NailReceptionFeedback::getRequestId, requestId)
                .last("limit 1"), false);
            String category = helpful ? "CONSUMER_HELPFUL" : "CONSUMER_UNHELPFUL";
            String safeNote = ReceptionContextAssembler.mask(note == null ? "" : note.trim());
            Date now = new Date();
            if (existing != null) {
                fbMapper.update(null, Wrappers.<NailReceptionFeedback>lambdaUpdate()
                    .eq(NailReceptionFeedback::getTenantId, tenantId)
                    .eq(NailReceptionFeedback::getId, existing.getId())
                    .set(NailReceptionFeedback::getReasonCategory, category)
                    .set(NailReceptionFeedback::getRootCause, helpful ? "NONE" : "CONSUMER_REPORTED")
                    .set(NailReceptionFeedback::getResolutionNote, safeNote)
                    .set(NailReceptionFeedback::getStatus, helpful ? "CONFIRMED" : "OPEN")
                    .set(NailReceptionFeedback::getUpdateTime, now));
                return new MessageFeedbackResult(messageId, helpful, true);
            }
            NailChannelMessage inbound = messageMapper.selectById(outbound.getReplyToMessageId());
            NailReceptionFeedback feedback = new NailReceptionFeedback();
            feedback.setTenantId(tenantId);
            feedback.setRequestId(requestId);
            feedback.setRequestHash(ReceptionHashes.sha256("CONSUMER_FEEDBACK", String.valueOf(messageId), category));
            feedback.setRunId(run.getId());
            feedback.setInboundMessageId(outbound.getReplyToMessageId());
            feedback.setOutboundMessageId(outbound.getId());
            feedback.setQuestionMasked(ReceptionContextAssembler.mask(inbound == null ? "" : inbound.getContent()));
            feedback.setOriginalReplyMasked(ReceptionContextAssembler.mask(outbound.getContent()));
            feedback.setCorrectedReplyMasked("");
            feedback.setReasonCategory(category);
            feedback.setRootCause(helpful ? "NONE" : "CONSUMER_REPORTED");
            feedback.setResolutionAction(helpful ? "NONE" : "PENDING_REVIEW");
            feedback.setRoute(run.getRoute() == null ? "" : run.getRoute());
            feedback.setPolicyResult(run.getStatus() == null ? "" : run.getStatus());
            feedback.setKnowledgeEvidenceJson(outbound.getRawPayload() == null ? "[]" : outbound.getRawPayload());
            feedback.setStatus(helpful ? "CONFIRMED" : "OPEN");
            feedback.setResolutionNote(safeNote);
            feedback.setOperatorId(consumerId);
            feedback.setReviewedTime(now);
            feedback.setExpiresTime(Date.from(now.toInstant().plus(properties.getFeedbackContentRetention())));
            fbMapper.insert(feedback);
            return new MessageFeedbackResult(messageId, helpful, true);
        });
    }

    private void processSynchronously(String tenantId, Long messageId) {
        Date now = new Date();
        String owner = "sync-" + UUID.randomUUID();
        Date lease = Date.from(now.toInstant().plus(properties.getProcessingTimeout()));
        if (messageMapper.claimForProcessing(tenantId, messageId, owner, now, lease) != 1) {
            return;
        }
        try {
            PreparedDelivery delivery = processingService.prepare(tenantId, messageId, owner);
            if (delivery.suppressed()) {
                processingService.completeSuppressed(tenantId, messageId, owner);
                return;
            }
            processingService.complete(tenantId, messageId, owner, delivery,
                "miniapp-out-" + delivery.outboundMessageId());
        } catch (RuntimeException failure) {
            log.warn("Consumer synchronous AI reception failed, messageId={}", messageId, failure);
            processingService.fail(tenantId, messageId, owner, "AI 接待处理异常", null);
        }
    }

    private NailChannelUser ensureChannelUser(String tenantId, Long consumerId) {
        String externalUserId = externalUserIdOf(consumerId);
        NailChannelUser existing = channelUserMapper.selectOne(Wrappers.<NailChannelUser>lambdaQuery()
            .eq(NailChannelUser::getTenantId, tenantId)
            .eq(NailChannelUser::getChannelCode, CHANNEL_CODE)
            .eq(NailChannelUser::getExternalUserId, externalUserId)
            .last("limit 1"), false);
        String nickname = resolveConsumerNickname(consumerId);
        if (existing != null) {
            if (!nickname.isBlank() && !nickname.equals(existing.getNickname())) {
                channelUserMapper.update(null, Wrappers.<NailChannelUser>lambdaUpdate()
                    .eq(NailChannelUser::getTenantId, tenantId)
                    .eq(NailChannelUser::getId, existing.getId())
                    .set(NailChannelUser::getNickname, nickname));
                existing.setNickname(nickname);
            }
            return existing;
        }
        NailChannelUser user = new NailChannelUser();
        user.setTenantId(tenantId);
        user.setRequestId(ReceptionHashes.stableRequestId("contact", tenantId, CHANNEL_CODE, externalUserId));
        user.setRequestHash(ReceptionHashes.sha256(CHANNEL_CODE, externalUserId));
        user.setChannelCode(CHANNEL_CODE);
        user.setExternalUserId(externalUserId);
        user.setUnionId("");
        user.setNickname(nickname);
        user.setAvatarUrl("");
        user.setPhoneMasked("");
        user.setStatus(ChannelContactStatus.CONTACT);
        user.setDelFlag("0");
        try {
            channelUserMapper.insert(user);
            return user;
        } catch (DuplicateKeyException race) {
            return channelUserMapper.selectOne(Wrappers.<NailChannelUser>lambdaQuery()
                .eq(NailChannelUser::getTenantId, tenantId)
                .eq(NailChannelUser::getChannelCode, CHANNEL_CODE)
                .eq(NailChannelUser::getExternalUserId, externalUserId)
                .last("limit 1"), false);
        }
    }

    private NailConversation ensureConversation(String tenantId, NailChannelUser user) {
        NailConversation existing = conversationMapper.selectOne(Wrappers.<NailConversation>lambdaQuery()
            .eq(NailConversation::getTenantId, tenantId)
            .eq(NailConversation::getChannelUserId, user.getId())
            .eq(NailConversation::getChannelCode, CHANNEL_CODE)
            .last("limit 1"), false);
        if (existing != null) {
            if (ReceptionConversationStatus.CLOSED.equals(existing.getStatus())) {
                conversationMapper.update(null, Wrappers.<NailConversation>lambdaUpdate()
                    .eq(NailConversation::getTenantId, tenantId)
                    .eq(NailConversation::getId, existing.getId())
                    .set(NailConversation::getStatus, ReceptionConversationStatus.AI_ACTIVE)
                    .set(NailConversation::getUpdateTime, new Date()));
                existing.setStatus(ReceptionConversationStatus.AI_ACTIVE);
            }
            return existing;
        }
        Date now = new Date();
        NailConversation conversation = new NailConversation();
        conversation.setTenantId(tenantId);
        conversation.setChannelUserId(user.getId());
        conversation.setChannelCode(CHANNEL_CODE);
        conversation.setStatus(ReceptionConversationStatus.AI_ACTIVE);
        conversation.setLastMessageTime(now);
        conversation.setUnresolvedCount(0);
        try {
            conversationMapper.insert(conversation);
            // 初次创建会话时写入一条 24h AI 欢迎消息
            insertWelcomeMessage(tenantId, user, conversation, now);
            return conversation;
        } catch (DuplicateKeyException race) {
            return conversationMapper.selectOne(Wrappers.<NailConversation>lambdaQuery()
                .eq(NailConversation::getTenantId, tenantId)
                .eq(NailConversation::getChannelUserId, user.getId())
                .eq(NailConversation::getChannelCode, CHANNEL_CODE)
                .last("limit 1"), false);
        }
    }

    private void insertWelcomeMessage(String tenantId, NailChannelUser user,
                                      NailConversation conversation, Date now) {
        try {
            NailChannelMessage welcome = new NailChannelMessage();
            welcome.setTenantId(tenantId);
            welcome.setChannelCode(CHANNEL_CODE);
            welcome.setExternalMessageId("welcome-" + conversation.getId());
            welcome.setExternalUserId(user.getExternalUserId());
            welcome.setSenderNickname("");
            welcome.setChannelUserId(user.getId());
            welcome.setConversationId(conversation.getId());
            welcome.setDirection("OUTBOUND");
            welcome.setMessageType("TEXT");
            welcome.setContent("您好！我是 LUMI 湖湘非遗穿戴甲 24 小时 AI 客服助手 ✨\n"
                + "我可以随时为您解答：\n"
                + "• 您的订单状态、美甲师手工制作轮次与顺丰物流轨迹\n"
                + "• 穿戴甲价目、手部测量建档、甲型尺寸挑选与佩戴护理\n"
                + "• 门店地址、营业时间与到店档期预约\n"
                + "请问有什么可以帮您？");
            welcome.setReceivedTime(now);
            welcome.setSentTime(now);
            welcome.setProcessedTime(now);
            welcome.setProcessedStatus("SENT");
            welcome.setRequestId("welcome-req-" + conversation.getId());
            welcome.setRequestHash(ReceptionHashes.sha256(welcome.getContent()));
            welcome.setAttemptCount(0);
            welcome.setMaxAttempts(1);
            welcome.setFailureReason("");
            messageMapper.insert(welcome);
        } catch (RuntimeException ignored) {
        }
    }

    private List<ChannelMessageVo> listMessages(String tenantId, Long conversationId,
                                                long afterMessageId, int limit) {
        int safeLimit = Math.min(Math.max(limit, 1), 200);
        return messageMapper.selectList(Wrappers.<NailChannelMessage>lambdaQuery()
                .eq(NailChannelMessage::getTenantId, tenantId)
                .eq(NailChannelMessage::getConversationId, conversationId)
                .gt(afterMessageId > 0, NailChannelMessage::getId, afterMessageId)
                .orderByAsc(NailChannelMessage::getCreateTime)
                .orderByAsc(NailChannelMessage::getId)
                .last("limit " + safeLimit))
            .stream().map(ConsumerReceptionService::toMessageVo).toList();
    }

    private String resolveConsumerNickname(Long consumerId) {
        try {
            ConsumerAccount account = consumerIdentities.requireActive(consumerId);
            if (account != null && account.getDisplayName() != null && !account.getDisplayName().isBlank()) {
                return account.getDisplayName().trim();
            }
        } catch (RuntimeException ignored) {
        }
        return "会员#" + consumerId;
    }

    private ExternalChannelsConfig buildExternalConfig() {
        return new ExternalChannelsConfig(
            properties.isWecomEnabled()
                || (properties.getWecomCustomerServiceUrl() != null && !properties.getWecomCustomerServiceUrl().isBlank()),
            properties.getWecomCorpId() == null ? "" : properties.getWecomCorpId(),
            properties.getWecomCustomerServiceUrl() == null ? "" : properties.getWecomCustomerServiceUrl(),
            properties.isWechatMpEnabled(),
            properties.getWechatMpAccountName() == null ? "LUMI NAIL 湖湘非遗穿戴甲" : properties.getWechatMpAccountName(),
            properties.getWechatMpFollowUrl() == null ? "" : properties.getWechatMpFollowUrl()
        );
    }

    public static String externalUserIdOf(Long consumerId) {
        return "consumer:" + consumerId;
    }

    private static ConversationVo toConversationVo(NailConversation item, NailChannelUser user) {
        return ConversationVo.builder()
            .id(item.getId())
            .channelUserId(item.getChannelUserId())
            .externalUserId(user == null ? "" : user.getExternalUserId())
            .nickname(user == null ? "" : user.getNickname())
            .channelCode(item.getChannelCode())
            .status(item.getStatus())
            .lastMessageTime(item.getLastMessageTime())
            .lastResponseTime(item.getLastResponseTime())
            .unresolvedCount(item.getUnresolvedCount())
            .handoffTaskId(item.getHandoffTaskId())
            .createTime(item.getCreateTime())
            .updateTime(item.getUpdateTime())
            .build();
    }

    private static ChannelMessageVo toMessageVo(NailChannelMessage item) {
        return ChannelMessageVo.builder()
            .id(item.getId())
            .conversationId(item.getConversationId())
            .replyToMessageId(item.getReplyToMessageId())
            .direction(item.getDirection())
            .messageType(item.getMessageType())
            .content(item.getContent())
            .processedStatus(item.getProcessedStatus())
            .receivedTime(item.getReceivedTime())
            .sentTime(item.getSentTime())
            .failureReason(item.getFailureReason())
            .createTime(item.getCreateTime())
            .evidenceSummary("OUTBOUND".equals(item.getDirection()) ? item.getRawPayload() : null)
            .build();
    }
}
