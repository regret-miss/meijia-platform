package org.ruoyi.common.chat.model;

/**
 * Thrown when a model or tool budget is exhausted; agentic loops must abort
 * instead of feeding the error back to the LLM as a tool result.
 */
public class ChatBudgetExceededException extends RuntimeException {

    public ChatBudgetExceededException(String message) {
        super(message);
    }
}
