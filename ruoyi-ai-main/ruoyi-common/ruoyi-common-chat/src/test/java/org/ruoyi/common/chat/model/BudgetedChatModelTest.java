package org.ruoyi.common.chat.model;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.output.TokenUsage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("dev")
class BudgetedChatModelTest {

    @AfterEach
    void cleanThreadState() {
        ChatBudgetContextHolder.clear();
    }

    private static ChatResponse response(int inputTokens, int outputTokens) {
        return ChatResponse.builder()
            .aiMessage(AiMessage.from("ok"))
            .tokenUsage(new TokenUsage(inputTokens, outputTokens))
            .build();
    }

    private static ChatRequest request() {
        return ChatRequest.builder().messages(UserMessage.from("hi")).build();
    }

    @Test
    void withoutBoundContextIsPurePassThrough() {
        ChatModel delegate = mock(ChatModel.class);
        when(delegate.chat(any(ChatRequest.class))).thenReturn(response(10, 5));

        ChatResponse result = new BudgetedChatModel(delegate).chat(request());

        assertEquals("ok", result.aiMessage().text());
        verify(delegate).chat(any(ChatRequest.class));
    }

    @Test
    void boundContextAccumulatesEveryModelCallAndToken() {
        ChatModel delegate = mock(ChatModel.class);
        when(delegate.chat(any(ChatRequest.class))).thenReturn(response(10, 5));

        RecordingContext context = new RecordingContext(Integer.MAX_VALUE);
        ChatBudgetContextHolder.set(context);
        ChatResponse result = new BudgetedChatModel(delegate).chat(request());

        assertEquals("ok", result.aiMessage().text());
        assertEquals(1, context.modelCalls);
        assertEquals(10, context.inputTokens());
        assertEquals(5, context.outputTokens());
    }

    @Test
    void exhaustedBudgetAbortsBeforeTouchingTheDelegate() {
        ChatModel delegate = mock(ChatModel.class);
        when(delegate.chat(any(ChatRequest.class))).thenReturn(response(10, 5));

        RecordingContext context = new RecordingContext(1);
        ChatBudgetContextHolder.set(context);
        BudgetedChatModel model = new BudgetedChatModel(delegate);
        assertEquals("ok", model.chat(request()).aiMessage().text());

        assertThrows(ChatBudgetExceededException.class, () -> model.chat(request()));
        // 预算内的第 1 次正常放行；第 2 次在进入委托前就被拒绝，不得再产生真实模型消耗
        verify(delegate, times(1)).chat(any(ChatRequest.class));
        assertFalse(context.lastAcquireResult);
    }

    @Test
    void nullTokenUsageIsToleratedWithoutAccounting() {
        ChatModel delegate = mock(ChatModel.class);
        when(delegate.chat(any(ChatRequest.class))).thenReturn(
            ChatResponse.builder().aiMessage(AiMessage.from("ok")).build());

        RecordingContext context = new RecordingContext(Integer.MAX_VALUE);
        ChatBudgetContextHolder.set(context);

        assertEquals("ok", new BudgetedChatModel(delegate).chat(request()).aiMessage().text());
        assertEquals(0, context.inputTokens());
        assertEquals(0, context.outputTokens());
        assertTrue(context.modelCalls > 0);
    }

    /** Minimal recording context: unlimited when maxModelCalls is huge, deny beyond the limit otherwise. */
    private static final class RecordingContext implements ChatBudgetContext {
        private final int maxModelCalls;
        private int modelCalls;
        private int inputTokens;
        private int outputTokens;
        private boolean lastAcquireResult = true;

        private RecordingContext(int maxModelCalls) {
            this.maxModelCalls = maxModelCalls;
        }

        @Override
        public boolean tryAcquireModelCall() {
            modelCalls++;
            lastAcquireResult = modelCalls <= maxModelCalls;
            return lastAcquireResult;
        }

        @Override
        public void recordTokens(Integer input, Integer output) {
            if (input != null) {
                inputTokens += input;
            }
            if (output != null) {
                outputTokens += output;
            }
        }

        @Override
        public int inputTokens() {
            return inputTokens;
        }

        @Override
        public int outputTokens() {
            return outputTokens;
        }
    }
}
