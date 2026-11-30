package org.ruoyi.nail.reception.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.output.TokenUsage;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.common.chat.domain.vo.chat.ChatModelVo;
import org.ruoyi.common.chat.service.chat.IChatModelService;
import org.ruoyi.factory.ChatServiceFactory;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.observability.ReceptionMetrics;
import org.ruoyi.nail.reception.service.ReceptionTenantModeService;
import org.ruoyi.service.chat.AbstractChatService;

import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@Tag("dev")
class RuoYiReceptionAnswerGeneratorTest {
    @Test
    void validAnswerSurvivesMissingUsageCountsAndCostUsesCentUnits() {
        ReceptionProperties properties = new ReceptionProperties();
        properties.setRulesOnly(false);
        properties.setModelEnabled(true);
        properties.setModelName("test-model");
        var configuration = new ChatModelVo();
        configuration.setProviderCode("test-provider");
        var modelService = mock(IChatModelService.class);
        when(modelService.selectModelByName("test-model")).thenReturn(configuration);
        var factory = mock(ChatServiceFactory.class);
        var provider = mock(AbstractChatService.class);
        var model = mock(ChatModel.class);
        when(factory.getOriginalService("test-provider")).thenReturn(provider);
        when(provider.buildChatModel(configuration)).thenReturn(model);
        var response = mock(ChatResponse.class);
        var usage = mock(TokenUsage.class);
        when(response.aiMessage()).thenReturn(AiMessage.from("{\"answer\":\"请保持干燥\",\"confidence\":0.8}"));
        when(response.tokenUsage()).thenReturn(usage);
        when(usage.inputTokenCount()).thenReturn(null, 1000);
        when(usage.outputTokenCount()).thenReturn(100, 1000);
        when(model.chat(any(ChatRequest.class))).thenReturn(response);
        var guard = mock(ReceptionModelGuard.class);
        when(guard.execute(anyString(), anyString(), any())).thenAnswer(invocation ->
            ((Supplier<?>) invocation.getArgument(2)).get());
        var metrics = mock(ReceptionMetrics.class);
        var generator = new RuoYiReceptionAnswerGenerator(properties, modelService, factory, guard,
            new ReceptionContextAssembler(), mock(ReceptionTenantModeService.class),
            mock(ConversationContextLoader.class), new ConversationSummarizer(), metrics,
            new ReceptionAnswerParser(new ObjectMapper()));

        GeneratedReceptionAnswer first = generator.generate("tenant-a", "如何护理", List.of());
        assertEquals("请保持干燥", first.content());
        assertEquals(0, first.inputTokens());
        assertEquals(100, first.outputTokens());
        generator.generate("tenant-a", "如何护理", List.of());
        verify(metrics).recordCost("tenant-a", "test-model", 0.2D);
    }
}
