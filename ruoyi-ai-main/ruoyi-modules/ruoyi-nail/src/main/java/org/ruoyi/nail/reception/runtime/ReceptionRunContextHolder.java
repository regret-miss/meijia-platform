package org.ruoyi.nail.reception.runtime;

import org.ruoyi.common.chat.model.ChatBudgetContextHolder;

/**
 * Typed accessor for the thread-scoped {@link ReceptionRunContext}.
 *
 * <p>Delegates to the shared chat budget holder so the model decorator and the
 * tool registry observe the very same run without a second ThreadLocal.</p>
 */
public final class ReceptionRunContextHolder {

    private ReceptionRunContextHolder() {
    }

    public static ReceptionRunContext current() {
        return (ReceptionRunContext) ChatBudgetContextHolder.current();
    }

    public static void set(ReceptionRunContext context) {
        ChatBudgetContextHolder.set(context);
    }

    public static void clear() {
        ChatBudgetContextHolder.clear();
    }
}
