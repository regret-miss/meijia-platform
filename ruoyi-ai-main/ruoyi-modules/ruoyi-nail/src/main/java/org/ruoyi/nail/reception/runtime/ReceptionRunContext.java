package org.ruoyi.nail.reception.runtime;

import org.ruoyi.common.chat.model.ChatBudgetContext;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Mutable per-run accounting shared by the reception worker thread and the
 * agent-loop thread.
 *
 * <p>Counters and token totals are written on the loop thread and read on the
 * worker thread after the future completes (happens-before via Future.get()).
 * Budget denial is expressed by {@code tryAcquire*} returning false so the
 * caller can abort before spending tokens or mutating business state.</p>
 *
 * <p>除计数预算外，run 还带一个绝对 deadline（构造时由 properties 决定）：
 * 计数只约束"调用几次"，deadline 约束"总共能待多久"，两者缺一都无法阻止
 * 慢 Redis/DB/模型把接待线程占满。</p>
 */
public final class ReceptionRunContext implements ChatBudgetContext {

    private final String tenantId;
    private final String requestId;
    private final int maxModelCalls;
    private final int maxToolCalls;
    /** 绝对截止时刻，{@link System#nanoTime()} 基准（不受系统时钟回拨影响）。 */
    private final long deadlineNanos;

    private volatile Long runId;
    private volatile Long inboundMessageId;
    private final AtomicInteger modelCalls = new AtomicInteger();
    private final AtomicInteger toolCalls = new AtomicInteger();
    private final AtomicInteger stepSequence = new AtomicInteger();
    private final AtomicInteger inputTokens = new AtomicInteger();
    private final AtomicInteger outputTokens = new AtomicInteger();

    public ReceptionRunContext(String tenantId, String requestId, int maxModelCalls, int maxToolCalls,
                               Duration runDeadline) {
        this.tenantId = tenantId;
        this.requestId = requestId;
        this.maxModelCalls = maxModelCalls;
        this.maxToolCalls = maxToolCalls;
        this.deadlineNanos = System.nanoTime() + (runDeadline == null ? 0L : runDeadline.toNanos());
    }

    /**
     * 剩余时间预算；已耗尽（含边界）时为 0 或负值。
     */
    public Duration remaining() {
        return Duration.ofNanos(deadlineNanos - System.nanoTime());
    }

    /** 剩余预算是否已耗尽：调用方必须在此为 true 时拒绝发起模型/工具调用。 */
    public boolean deadlineExhausted() {
        return remaining().compareTo(Duration.ZERO) <= 0;
    }

    /** Binds the persisted run id once the run row has been inserted. */
    public void bindRunId(Long runId) {
        this.runId = runId;
    }

    public Long runId() {
        return runId;
    }

    public void bindInboundMessageId(Long inboundMessageId) {
        this.inboundMessageId = inboundMessageId;
    }

    public Long inboundMessageId() {
        return inboundMessageId;
    }

    public String tenantId() {
        return tenantId;
    }

    public String requestId() {
        return requestId;
    }

    @Override
    public boolean tryAcquireModelCall() {
        return modelCalls.incrementAndGet() <= maxModelCalls;
    }

    /** Registers one tool call; false means the tool-call budget is exhausted. */
    public boolean tryAcquireToolCall() {
        return toolCalls.incrementAndGet() <= maxToolCalls;
    }

    /** Allocates the next audit step number; tool steps come first, the final decision step follows. */
    public int nextStepNo() {
        return stepSequence.incrementAndGet();
    }

    @Override
    public void recordTokens(Integer input, Integer output) {
        if (input != null && input > 0) {
            inputTokens.addAndGet(input);
        }
        if (output != null && output > 0) {
            outputTokens.addAndGet(output);
        }
    }

    @Override
    public int inputTokens() {
        return inputTokens.get();
    }

    @Override
    public int outputTokens() {
        return outputTokens.get();
    }
}
