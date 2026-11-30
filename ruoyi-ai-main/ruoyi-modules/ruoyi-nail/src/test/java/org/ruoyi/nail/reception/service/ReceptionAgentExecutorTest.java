package org.ruoyi.nail.reception.service;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.nail.reception.ai.ConversationContextLoader;
import org.ruoyi.nail.reception.ai.ConversationSummarizer;
import org.ruoyi.nail.reception.ai.ReceptionContextAssembler;
import org.ruoyi.nail.reception.ai.ReceptionOutputValidator;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.observability.ReceptionMetrics;
import org.ruoyi.nail.reception.observability.ReceptionTraceRecorder;
import org.ruoyi.nail.reception.runtime.ReceptionRunContext;
import org.ruoyi.nail.reception.tool.ReceptionAgentFactory;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * AgentLoop 预算与可中断执行：超时后底层任务必须被强制中断，
 * 不能占用 agent-loop 线程池的线程。
 */
@ExtendWith(MockitoExtension.class)
@Tag("dev")
class ReceptionAgentExecutorTest {

    private static final String TENANT = "t1";

    @Mock private ReceptionAgentFactory agentFactory;
    @Mock private ConversationContextLoader contextLoader;
    @Mock private ConversationSummarizer summarizer;
    @Mock private ReceptionContextAssembler contextAssembler;
    @Mock private ReceptionOutputValidator outputValidator;
    @Mock private ReceptionMetrics metrics;
    @Mock private ReceptionTraceRecorder traceRecorder;

    @Test
    void timeoutCancelsUnderlyingTaskInsteadOfLeakingIt() throws Exception {
        AtomicBoolean interrupted = new AtomicBoolean(false);
        // 单线程池：若超时后任务不被取消，后续验证窗口内线程仍被占用且中断标志不会置位
        ExecutorService loopExecutor = Executors.newSingleThreadExecutor();
        try {
            // 注意：sleep 可被 cancel(true) 中断，真实模型 HTTP 调用不保证响应中断
            lenient().when(agentFactory.chat(anyString(), anyString(), anyString())).thenAnswer(invocation -> {
                try {
                    Thread.sleep(5000);
                    return "should not finish";
                } catch (InterruptedException expected) {
                    interrupted.set(true);
                    Thread.currentThread().interrupt();
                    return null;
                }
            });

            ReceptionProperties properties = new ReceptionProperties();
            properties.setModelTimeout(Duration.ofMillis(120));
            ReceptionAgentExecutor executor = new ReceptionAgentExecutor(agentFactory, contextLoader,
                summarizer, contextAssembler, outputValidator, metrics, properties, loopExecutor,
                traceRecorder);

            long start = System.nanoTime();
            ReceptionDecision decision = executor.execute(TENANT, "帮我预约", null, null);
            long elapsedMillis = (System.nanoTime() - start) / 1_000_000;

            assertNull(decision, "超时必须返回 null 由路由回落其它路径");
            assertTrue(elapsedMillis < 3000, "超时返回不应等待底层任务自然结束，实测 " + elapsedMillis + "ms");
            assertTrue(interrupted.get(), "超时后必须向底层任务发送中断，而不是任其继续占用线程");
            // 无 run 上下文：归因模型自身超时
            verify(metrics).event("agent_loop_timeout", TENANT);
        } finally {
            loopExecutor.shutdownNow();
            assertTrue(loopExecutor.awaitTermination(5, TimeUnit.SECONDS));
        }
    }

    /**
     * run 的绝对 deadline 已耗尽时不得再加载上下文或提交循环，走既有超时降级。
     * 归因走 {@code agent_loop_deadline_exhausted}：由 run 预算决定的上限必须与模型自身超时区分。
     */
    @Test
    void exhaustedRunDeadlineSkipsAgentLoopAndDegradesThroughTimeoutPath() {
        ExecutorService idleExecutor = mock(ExecutorService.class);
        ReceptionAgentExecutor executor = new ReceptionAgentExecutor(agentFactory, contextLoader,
            summarizer, contextAssembler, outputValidator, metrics, new ReceptionProperties(), idleExecutor,
            traceRecorder);
        ReceptionRunContext runContext = new ReceptionRunContext(TENANT, "req-0001", 3, 3, Duration.ZERO);

        assertNull(executor.execute(TENANT, "帮我预约", null, runContext));

        verify(metrics).event("agent_loop_deadline_exhausted", TENANT);
        verify(idleExecutor, never()).submit(any(Callable.class));
        verifyNoInteractions(contextLoader);
    }

    /**
     * 上下文加载是没有超时的 DB 读取：加载耗时把 run 预算吃光后必须重算 remaining，
     * 不得再提交循环（否则绝对 deadline 会被这段读取越过）。
     */
    @Test
    void contextLoadingThatConsumesRunBudgetSkipsLoopSubmission() {
        ExecutorService idleExecutor = mock(ExecutorService.class);
        lenient().when(contextLoader.loadRecentTurns(anyString(), anyLong())).thenAnswer(invocation -> {
            Thread.sleep(250);
            return List.of();
        });
        ReceptionAgentExecutor executor = new ReceptionAgentExecutor(agentFactory, contextLoader,
            summarizer, contextAssembler, outputValidator, metrics, new ReceptionProperties(), idleExecutor,
            traceRecorder);
        ReceptionRunContext runContext = new ReceptionRunContext(TENANT, "req-0001", 3, 3, Duration.ofMillis(100));

        assertNull(executor.execute(TENANT, "帮我预约", 7L, runContext));

        verify(metrics).event("agent_loop_deadline_exhausted", TENANT);
        verify(idleExecutor, never()).submit(any(Callable.class));
        verifyNoInteractions(summarizer);
    }
}
