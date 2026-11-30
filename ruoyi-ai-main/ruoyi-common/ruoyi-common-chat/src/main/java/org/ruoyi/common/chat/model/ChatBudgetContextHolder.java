package org.ruoyi.common.chat.model;

/**
 * Thread-scoped carrier for the current {@link ChatBudgetContext}.
 *
 * <p>Set on the thread that drives the agentic loop and cleared in a finally
 * block, so thread-pool reuse can never leak budget state across runs.</p>
 */
public final class ChatBudgetContextHolder {

    private static final ThreadLocal<ChatBudgetContext> CURRENT = new ThreadLocal<>();

    private ChatBudgetContextHolder() {
    }

    public static ChatBudgetContext current() {
        return CURRENT.get();
    }

    public static void set(ChatBudgetContext context) {
        CURRENT.set(context);
    }

    public static void clear() {
        CURRENT.remove();
    }
}
