package org.ruoyi.nail.reception.job;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.reception.channel.ChannelAdapterRouter;
import org.ruoyi.nail.reception.channel.ChannelOutboundMessage;
import org.ruoyi.nail.reception.channel.OutboundSendGuard;
import org.ruoyi.nail.reception.channel.SendResult;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.domain.NailChannelMessage;
import org.ruoyi.nail.reception.mapper.NailChannelMessageMapper;
import org.ruoyi.nail.reception.lock.ReceptionConversationLockExecutor;
import org.ruoyi.nail.reception.observability.ReceptionMetrics;
import org.ruoyi.nail.reception.service.PreparedDelivery;
import org.ruoyi.nail.reception.service.ReceptionMessageDispatcher;
import org.ruoyi.nail.reception.service.ReceptionProcessingService;
import org.ruoyi.nail.reception.service.ReceptionHashes;
import org.ruoyi.nail.reception.service.ReceptionTenantLimiter;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executor;

@Slf4j
@Service
public class ReceptionMessageWorker implements ReceptionMessageDispatcher {
    private final NailChannelMessageMapper messageMapper;
    private final ReceptionProcessingService processingService;
    private final ChannelAdapterRouter adapterRouter;
    private final ReceptionProperties properties;
    private final ReceptionConversationLockExecutor conversationLock;
    private final ReceptionTenantLimiter tenantLimiter;
    private final ReceptionMetrics metrics;
    private final Executor receptionExecutor;
    private final List<OutboundSendGuard> outboundGuards;

    public ReceptionMessageWorker(NailChannelMessageMapper messageMapper,
                                  ReceptionProcessingService processingService,
                                  ChannelAdapterRouter adapterRouter, ReceptionProperties properties,
                                  ReceptionConversationLockExecutor conversationLock,
                                  ReceptionTenantLimiter tenantLimiter,
                                  ReceptionMetrics metrics,
                                  @Qualifier("nailReceptionExecutor") Executor receptionExecutor,
                                  List<OutboundSendGuard> outboundGuards) {
        this.messageMapper = messageMapper;
        this.processingService = processingService;
        this.adapterRouter = adapterRouter;
        this.properties = properties;
        this.conversationLock = conversationLock;
        this.tenantLimiter = tenantLimiter;
        this.metrics = metrics;
        this.receptionExecutor = receptionExecutor;
        this.outboundGuards = outboundGuards;
    }

    @Override
    public void dispatch(String tenantId, Long messageId) {
        if (tenantId == null || tenantId.isBlank()) {
            log.error("Reception dispatch rejected because tenant is missing, messageId={}", messageId);
            return;
        }
        tenantLimiter.submit(tenantId, receptionExecutor,
            () -> TenantHelper.dynamic(tenantId, () -> processOrdered(tenantId, messageId)));
    }

    private void processOrdered(String tenantId, Long messageId) {
        NailChannelMessage message = messageMapper.selectOne(Wrappers.<NailChannelMessage>lambdaQuery()
            .eq(NailChannelMessage::getTenantId, tenantId).eq(NailChannelMessage::getId, messageId)
            .eq(NailChannelMessage::getDirection, "INBOUND").last("limit 1"), false);
        if (message == null) {
            return;
        }
        if (messageMapper.countEarlierUnprocessed(tenantId, message.getChannelCode(),
            message.getExternalUserId(), message.getReceivedTime(), message.getId()) > 0) {
            metrics.event("out_of_order_deferred", tenantId);
            return;
        }
        String identity = ReceptionHashes.sha256(tenantId, message.getChannelCode(), message.getExternalUserId());
        conversationLock.execute("nail:reception:conversation:" + identity,
            () -> {
                process(tenantId, messageId);
                return null;
            });
    }

    private void process(String tenantId, Long messageId) {
        Date now = new Date();
        String processingOwner = UUID.randomUUID().toString();
        Date leaseExpiresTime = Date.from(now.toInstant().plus(properties.getProcessingTimeout()));
        if (messageMapper.claimForProcessing(tenantId, messageId, processingOwner, now, leaseExpiresTime) != 1) {
            metrics.event("claim_missed", tenantId);
            return;
        }
        NailChannelMessage claimed = messageMapper.selectOne(Wrappers.<NailChannelMessage>lambdaQuery()
            .eq(NailChannelMessage::getTenantId, tenantId).eq(NailChannelMessage::getId, messageId)
            .eq(NailChannelMessage::getProcessingOwner, processingOwner)
            .last("limit 1"), false);
        if (claimed == null) {
            return;
        }
        try {
            PreparedDelivery delivery = processingService.prepare(tenantId, messageId, processingOwner);
            if (delivery.suppressed()) {
                processingService.completeSuppressed(tenantId, messageId, processingOwner);
                metrics.event("manual_suppressed", tenantId);
                return;
            }
            if (delivery.alreadySent()) {
                processingService.complete(tenantId, messageId, processingOwner, delivery,
                    delivery.sentExternalMessageId());
                return;
            }
            // 渠道级外呼守卫（如企微 48h 会话窗口）：任一拒绝即失败落库且不再自动重试
            for (OutboundSendGuard guard : outboundGuards) {
                String rejected = guard.rejectionReason(tenantId, delivery.channelCode(),
                    delivery.externalUserId(), now);
                if (rejected != null) {
                    processingService.fail(tenantId, messageId, processingOwner, rejected, null);
                    metrics.event("outbound_guard_rejected", tenantId);
                    log.warn("Reception outbound blocked by guard, tenantId={}, messageId={}, reason={}",
                        tenantId, messageId, rejected);
                    return;
                }
            }
            SendResult result = adapterRouter.require(delivery.channelCode()).send(
                new ChannelOutboundMessage(delivery.outboundMessageId(), tenantId, delivery.externalUserId(),
                    delivery.messageType(), delivery.content(), delivery.idempotencyKey()));
            if (!result.success()) {
                throw new IllegalStateException(result.failureReason());
            }
            processingService.complete(tenantId, messageId, processingOwner, delivery,
                result.externalMessageId());
            metrics.event("message_processed", tenantId);
        } catch (RuntimeException failure) {
            int attempt = claimed.getAttemptCount() == null ? 1 : claimed.getAttemptCount();
            int maxAttempts = claimed.getMaxAttempts() == null ? properties.getMaxAttempts()
                : claimed.getMaxAttempts();
            Date nextAttempt = attempt >= maxAttempts ? null
                : Date.from(new Date().toInstant().plus(retryDelay(attempt)));
            processingService.fail(tenantId, messageId, processingOwner, safeFailure(failure), nextAttempt);
            metrics.event(nextAttempt == null ? "message_dead_lettered" : "message_failed", tenantId);
            log.warn("Reception message processing failed, tenantId={}, messageId={}, attempt={}, retry={}",
                tenantId, messageId, attempt, nextAttempt != null);
        }
    }

    static Duration retryDelay(int attempt) {
        return attempt <= 1 ? Duration.ofMinutes(1)
            : attempt == 2 ? Duration.ofMinutes(5) : Duration.ofMinutes(30);
    }

    static String safeFailure(Throwable failure) {
        String raw = failure == null ? "" : failure.getMessage();
        if (raw == null || raw.isBlank()) {
            return "接待消息处理失败";
        }
        String sanitized = raw
            .replaceAll("(?i)(token|authorization|secret|api[-_ ]?key)\\s*[:=]\\s*\\S+", "$1=[REDACTED]")
            .replaceAll("https?://\\S+", "[URL_REDACTED]");
        return sanitized.length() <= 500 ? sanitized : sanitized.substring(0, 500);
    }
}
