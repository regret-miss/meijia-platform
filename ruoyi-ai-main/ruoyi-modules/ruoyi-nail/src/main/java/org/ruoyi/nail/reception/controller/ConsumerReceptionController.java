package org.ruoyi.nail.reception.controller;

import cn.dev33.satoken.annotation.SaIgnore;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.security.ConsumerWebConfiguration;
import org.ruoyi.nail.reception.dto.ChannelMessageVo;
import org.ruoyi.nail.reception.service.ConsumerReceptionService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * 消费者端（UniApp 小程序 / H5）24 小时 AI 智能客服接口。
 *
 * <p>认证方式：由 {@link ConsumerWebConfiguration} 统一校验 {@code X-Nail-Token} 并注入
 * {@link ConsumerPrincipal}，与订单、购物车、手部档案等消费者接口完全一致。</p>
 */
@SaIgnore
@RestController
@RequestMapping("/open/nail/support")
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "nail.consumer", name = "enabled", havingValue = "true")
public class ConsumerReceptionController {

    private final ConsumerReceptionService supportService;

    /**
     * 获取或初始化当前消费者的 24h AI 客服会话、历史消息、快捷提问胶囊及微信客服/公众号配置。
     */
    @GetMapping("/session")
    public R<ConsumerReceptionService.SupportSessionView> session(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal) {
        return R.ok(supportService.getOrInitSession(principal.tenantId(), principal.consumerId()));
    }

    /**
     * 增量拉取客服消息（用于转人工后接收后台店员回复）。
     */
    @GetMapping("/messages")
    public R<List<ChannelMessageVo>> messages(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @RequestParam(defaultValue = "0") long afterMessageId,
        @RequestParam(defaultValue = "50") int limit) {
        return R.ok(supportService.pollMessages(principal.tenantId(), principal.consumerId(), afterMessageId, limit));
    }

    /**
     * 发送消息给 24h AI 客服（若处于 AI_ACTIVE 状态，同步返回 AI 回答；若处于 HANDOFF/MANUAL_ACTIVE，入队由人工回复）。
     */
    @PostMapping("/messages")
    public R<ConsumerReceptionService.SupportSendResult> send(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @Valid @RequestBody SendSupportMessageBody body) {
        return R.ok(supportService.sendMessage(
            principal.tenantId(),
            principal.consumerId(),
            body.clientMessageId(),
            body.content(),
            body.orderId()
        ));
    }

    /**
     * SSE 流式发送消息接口（面向 H5 / Web / 支持 EventSource 的客户端，分段推送 AI 回复降低首字感知延迟）。
     */
    @PostMapping(value = "/messages/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter sendStream(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @Valid @RequestBody SendSupportMessageBody body) {
        SseEmitter emitter = new SseEmitter(45_000L);
        String tenantId = principal.tenantId();
        Long consumerId = principal.consumerId();
        CompletableFuture.runAsync(() -> {
            try {
                emitter.send(SseEmitter.event().name("start").data(Map.of("status", "thinking")));
                ConsumerReceptionService.SupportSendResult result = supportService.sendMessage(
                    tenantId, consumerId, body.clientMessageId(), body.content(), body.orderId());
                if (result.reply() != null && result.reply().content() != null) {
                    String content = result.reply().content();
                    int chunkSize = 18;
                    for (int i = 0; i < content.length(); i += chunkSize) {
                        String chunk = content.substring(i, Math.min(content.length(), i + chunkSize));
                        emitter.send(SseEmitter.event().name("delta").data(Map.of("text", chunk)));
                    }
                }
                emitter.send(SseEmitter.event().name("done").data(result));
                emitter.complete();
            } catch (Exception failure) {
                try {
                    emitter.send(SseEmitter.event().name("error")
                        .data(Map.of("message", "智能礼宾暂时繁忙，请稍后重试")));
                } catch (Exception ignored) {
                }
                emitter.completeWithError(failure);
            }
        });
        return emitter;
    }

    /**
     * 消费者对单条 AI 回答提交有帮助 / 待改进反馈（直连后台接待质量与回归体系）。
     */
    @PostMapping("/messages/{messageId}/feedback")
    public R<ConsumerReceptionService.MessageFeedbackResult> feedback(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @PathVariable Long messageId,
        @Valid @RequestBody MessageFeedbackBody body) {
        return R.ok(supportService.submitMessageFeedback(
            principal.tenantId(),
            principal.consumerId(),
            messageId,
            Boolean.TRUE.equals(body.helpful()),
            body.note()
        ));
    }

    /**
     * 消费者主动请求转接人工店员。
     */
    @PostMapping("/handoff")
    public R<ConsumerReceptionService.SupportSessionView> handoff(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @RequestBody(required = false) HandoffRequestBody body) {
        return R.ok(supportService.requestHumanHandoff(
            principal.tenantId(),
            principal.consumerId(),
            body == null ? null : body.reason()
        ));
    }

    /**
     * 消费者主动恢复 24h AI 客服自动接待。
     */
    @PostMapping("/resume-ai")
    public R<ConsumerReceptionService.SupportSessionView> resumeAi(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal) {
        return R.ok(supportService.resumeAiMode(principal.tenantId(), principal.consumerId()));
    }

    public record SendSupportMessageBody(
        @Size(max = 64) String clientMessageId,
        @NotBlank @Size(max = 2000) String content,
        Long orderId
    ) {}

    public record HandoffRequestBody(@Size(max = 200) String reason) {}

    public record MessageFeedbackBody(Boolean helpful, @Size(max = 200) String note) {}
}
