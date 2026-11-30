package org.ruoyi.common.chat.model;

/**
 * Per-run budget accounting for chat model invocations.
 *
 * <p>Implementations own the limit and the counters; the decorator only forwards
 * the decision, so callers running without a bound context stay unaccounted and
 * keep their exact previous behavior.</p>
 */
public interface ChatBudgetContext {

    /**
     * Registers one model call. Returns false when the budget is exhausted;
     * the caller must then abort before spending any tokens.
     */
    boolean tryAcquireModelCall();

    /** Accumulates real token usage reported by the provider; null entries are tolerated. */
    void recordTokens(Integer inputTokens, Integer outputTokens);

    int inputTokens();

    int outputTokens();
}
