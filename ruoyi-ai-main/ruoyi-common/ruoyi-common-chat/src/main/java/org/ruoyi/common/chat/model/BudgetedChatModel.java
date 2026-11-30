package org.ruoyi.common.chat.model;

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.output.TokenUsage;

/**
 * Decorator that accounts every underlying model call against the thread-scoped
 * {@link ChatBudgetContext}.
 *
 * <p>Without a bound context it is a pure pass-through, so un-instrumented
 * callers keep their exact previous behavior. The budget check runs before the
 * network call: an exhausted run must not spend tokens.</p>
 */
public class BudgetedChatModel implements ChatModel {

    private final ChatModel delegate;

    public BudgetedChatModel(ChatModel delegate) {
        this.delegate = delegate;
    }

    @Override
    public ChatResponse doChat(ChatRequest chatRequest) {
        ChatBudgetContext context = ChatBudgetContextHolder.current();
        if (context == null) {
            return delegate.chat(chatRequest);
        }
        if (!context.tryAcquireModelCall()) {
            throw new ChatBudgetExceededException("chat model budget exhausted");
        }
        ChatResponse response = delegate.chat(chatRequest);
        if (response != null && response.tokenUsage() != null) {
            TokenUsage usage = response.tokenUsage();
            context.recordTokens(usage.inputTokenCount(), usage.outputTokenCount());
        }
        return response;
    }
}
