package org.ruoyi.nail.reception.ai;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.response.ChatResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.common.chat.domain.vo.chat.ChatModelVo;
import org.ruoyi.common.chat.service.chat.IChatModelService;
import org.ruoyi.factory.ChatServiceFactory;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.observability.ReceptionMetrics;
import org.ruoyi.nail.reception.rag.KnowledgeEvidence;
import org.ruoyi.nail.reception.service.ReceptionTenantModeService;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;

/**
 * 阶段 B 升级：模型返回的 confidence + token usage 真实上报，移除硬编码。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RuoYiReceptionAnswerGenerator implements ReceptionAnswerGenerator {

    private final ReceptionProperties properties;
    private final IChatModelService chatModelService;
    private final ChatServiceFactory chatServiceFactory;
    private final ReceptionModelGuard modelGuard;
    private final ReceptionContextAssembler contextAssembler;
    private final ReceptionTenantModeService tenantModeService;
    private final ConversationContextLoader contextLoader;
    private final ConversationSummarizer summarizer;
    private final ReceptionMetrics metrics;
    private final ReceptionAnswerParser answerParser;

    @Override
    public GeneratedReceptionAnswer generate(String tenantId, String question,
                                              List<KnowledgeEvidence> evidence) {
        return generate(tenantId, question, evidence, null);
    }

    /**
     * 阶段 B 新增重载：调用方传入 conversationId 以加载历史上下文。
     * 调用方传 null 时与原行为一致（无历史）。
     */
    public GeneratedReceptionAnswer generate(String tenantId, String question,
                                              List<KnowledgeEvidence> evidence,
                                              Long conversationId) {
        if (properties.isRulesOnly() || !properties.isModelEnabled() || tenantModeService.isRulesOnly(tenantId)) {
            throw new ReceptionModelUnavailableException(ReceptionModelFailureCode.NOT_CONFIGURED,
                "reception model is disabled by policy");
        }
        if (properties.getModelName() == null || properties.getModelName().isBlank()) {
            throw new ReceptionModelUnavailableException(ReceptionModelFailureCode.NOT_CONFIGURED,
                "reception model is not configured");
        }
        ChatModelVo configuration = chatModelService.selectModelByName(properties.getModelName());
        if (configuration == null) {
            throw new ReceptionModelUnavailableException(ReceptionModelFailureCode.NOT_CONFIGURED,
                "configured reception model does not exist");
        }
        try {
            GeneratedReceptionAnswer answer = modelGuard.execute(tenantId, properties.getModelName(),
                () -> invoke(configuration, tenantId, question, evidence, conversationId));
            tenantModeService.recordModelSuccess(tenantId);
            return answer;
        } catch (ReceptionModelUnavailableException failure) {
            try {
                tenantModeService.recordModelFailure(tenantId, failure.getFailureCode().name());
            } catch (RuntimeException ignored) {
                // Model degradation persistence must never replace the original model failure.
            }
            throw failure;
        }
    }

    private GeneratedReceptionAnswer invoke(ChatModelVo configuration, String tenantId, String question,
                                              List<KnowledgeEvidence> evidence, Long conversationId) {
        // 阶段 B：加载多轮上下文 + 摘要（排除当前正在处理的入站消息，防止上下文重复）
        org.ruoyi.nail.reception.runtime.ReceptionRunContext runContext =
            org.ruoyi.nail.reception.runtime.ReceptionRunContextHolder.current();
        Long excludeMessageId = runContext == null ? null : runContext.inboundMessageId();
        List<ConversationContextLoader.ConversationTurn> history = conversationId == null
            ? Collections.emptyList()
            : (excludeMessageId == null
                ? contextLoader.loadRecentTurns(tenantId, conversationId)
                : contextLoader.loadRecentTurns(tenantId, conversationId, excludeMessageId));
        String summary = summarizer.summarize(history);

        // 阶段 E：上报上下文轮数
        metrics.recordContextLoaded(tenantId, history.size());

        String prompt = contextAssembler.assemble(question, evidence, history, summary);

        try {
            ChatModel model = chatServiceFactory.getOriginalService(configuration.getProviderCode())
                .buildChatModel(configuration);
            ChatResponse response = model.chat(dev.langchain4j.model.chat.request.ChatRequest.builder()
                .messages(dev.langchain4j.data.message.UserMessage.from(prompt))
                .build());
            AiMessage aiMessage = response == null ? null : response.aiMessage();
            String answer = aiMessage == null ? null : aiMessage.text();
            if (answer == null || answer.isBlank()) {
                throw new ReceptionModelUnavailableException(ReceptionModelFailureCode.EMPTY_RESPONSE,
                    "reception model returned an empty answer");
            }

            // 阶段 B：真实读取 token usage
            int inputTokens = 0;
            int outputTokens = 0;
            if (response != null && response.tokenUsage() != null) {
                inputTokens = nonNegative(response.tokenUsage().inputTokenCount());
                outputTokens = nonNegative(response.tokenUsage().outputTokenCount());
            }

            // Rough estimate only: 0.001 yuan / 1,000 tokens = 0.0001 cent / token.
            String modelName = properties.getModelName();
            metrics.recordTokenUsage(tenantId, modelName, inputTokens, outputTokens);
            double estimatedCostCent = ((long) inputTokens + outputTokens) * 0.0001D;
            metrics.recordCost(tenantId, modelName, estimatedCostCent);

            // 置信度真实化：解析模型自评的结构化 JSON
            ReceptionAnswerParser.ParsedAnswer parsed = answerParser.parse(answer,
                evidence != null && !evidence.isEmpty());
            if (parsed.answer().isBlank()) {
                throw new ReceptionModelUnavailableException(ReceptionModelFailureCode.EMPTY_RESPONSE,
                    "reception model returned an empty answer");
            }

            return new GeneratedReceptionAnswer(parsed.answer(), parsed.confidence(), inputTokens, outputTokens);
        } catch (ReceptionModelUnavailableException known) {
            throw known;
        } catch (RuntimeException failure) {
            throw new ReceptionModelUnavailableException(ReceptionModelFailureCode.PROVIDER_ERROR,
                "reception model call failed", failure);
        }
    }

    private static int nonNegative(Integer value) {
        return value == null ? 0 : Math.max(0, value);
    }
}
