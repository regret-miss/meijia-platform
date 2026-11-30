package org.ruoyi.nail.reception.config;

import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Qualifier;
import org.ruoyi.nail.reception.observability.ReceptionMetrics;
import org.ruoyi.nail.reception.tool.ReceptionCapability;
import org.ruoyi.nail.reception.tool.ReceptionToolRegistry;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

@Configuration
@EnableScheduling
@EnableConfigurationProperties(ReceptionProperties.class)
public class ReceptionModuleConfiguration {

    @Bean
    public SmartInitializingSingleton nailReceptionAgentLoopSafety(ReceptionProperties properties) {
        return () -> {
            if (properties.isAgentLoopEnabled() && !properties.isAgentLoopBudgetConfirmed()) {
                throw new IllegalStateException("nail.reception.agent-loop-enabled requires "
                    + "nail.reception.agent-loop-budget-confirmed=true: the agent loop must not be enabled "
                    + "without model/tool budget enforcement and per-call step audit");
            }
        };
    }

    /**
     * 启动期护栏（驱动来源是真实注册表，新增工具自动纳入校验）：
     * <ul>
     *   <li>每个已注册工具都必须配显式超时，缺项直接启动失败——不允许回落隐式默认
     *       （慢 Redis/DB 阻塞 agent 循环属于必须提前暴露的配置错误）；</li>
     *   <li>工具超时必须落在 run 绝对 deadline 之内：超出部分永远无法被兑现，
     *       只会让"工具超时"与"run 预算耗尽"混为一谈。</li>
     * </ul>
     */
    @Bean
    public SmartInitializingSingleton nailReceptionToolTimeoutSafety(ReceptionProperties properties,
                                                                     ReceptionToolRegistry registry) {
        return () -> {
            long runDeadlineMillis = properties.getRunDeadline().toMillis();
            for (ReceptionCapability capability : registry.registeredCapabilities()) {
                String name = capability.name();
                Duration explicit = properties.getToolTimeouts().get(name);
                if (explicit == null || explicit.isZero() || explicit.isNegative()) {
                    throw new IllegalStateException("nail.reception.tool-timeouts must declare a positive timeout for "
                        + name + ": every registered reception tool needs an explicit bound");
                }
                if (explicit.toMillis() > runDeadlineMillis) {
                    throw new IllegalStateException("nail.reception.tool-timeouts." + name + "=" + explicit
                        + " exceeds nail.reception.run-deadline=" + properties.getRunDeadline()
                        + ": a tool timeout longer than the run deadline cannot be honoured, "
                        + "the call would always be cut off by the run budget");
                }
            }
        };
    }

    @Bean("nailReceptionExecutor")
    public ThreadPoolTaskExecutor nailReceptionExecutor(ReceptionProperties properties) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(properties.getWorkerThreads());
        executor.setMaxPoolSize(properties.getWorkerThreads());
        executor.setQueueCapacity(properties.getQueueCapacity());
        executor.setThreadNamePrefix("nail-reception-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        return executor;
    }

    @Bean("nailKnowledgeIndexExecutor")
    public ThreadPoolTaskExecutor nailKnowledgeIndexExecutor(ReceptionProperties properties) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(properties.getKnowledgeWorkerThreads());
        executor.setMaxPoolSize(properties.getKnowledgeWorkerThreads());
        executor.setQueueCapacity(properties.getKnowledgeQueueCapacity());
        executor.setThreadNamePrefix("nail-knowledge-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        return executor;
    }

    @Bean
    public SmartInitializingSingleton nailReceptionQueueMetrics(
        @Qualifier("nailReceptionExecutor") ThreadPoolTaskExecutor messageExecutor,
        @Qualifier("nailKnowledgeIndexExecutor") ThreadPoolTaskExecutor knowledgeExecutor,
        ReceptionMetrics metrics) {
        return () -> {
            metrics.bindExecutorQueue("message", messageExecutor.getThreadPoolExecutor().getQueue());
            metrics.bindExecutorQueue("knowledge", knowledgeExecutor.getThreadPoolExecutor().getQueue());
        };
    }

    @Bean(value = "nailReceptionModelExecutor", destroyMethod = "shutdown")
    public ExecutorService nailReceptionModelExecutor(ReceptionProperties properties, ReceptionMetrics metrics) {
        int workers = properties.getModelWorkerThreads();
        ThreadPoolExecutor executor = new ThreadPoolExecutor(workers, workers, 0L, TimeUnit.MILLISECONDS,
            properties.getModelQueueCapacity() == 0 ? new SynchronousQueue<>()
                : new LinkedBlockingQueue<>(properties.getModelQueueCapacity()),
            namedFactory("nail-model-"), new ThreadPoolExecutor.AbortPolicy());
        metrics.bindExecutorQueue("model", executor.getQueue());
        return executor;
    }

    /**
     * Agent 工具循环专用池：与普通接待 worker 隔离。
     * 循环在池内可被超时中断（cancel(true)），AbortPolicy 保证过载时快速失败由路由回落。
     */
    @Bean(value = "nailAgentLoopExecutor", destroyMethod = "shutdown")
    public ExecutorService nailAgentLoopExecutor(ReceptionProperties properties, ReceptionMetrics metrics) {
        ThreadPoolExecutor executor = new ThreadPoolExecutor(properties.getWorkerThreads(),
            properties.getWorkerThreads(), 0L, TimeUnit.MILLISECONDS,
            new LinkedBlockingQueue<>(properties.getQueueCapacity()),
            namedFactory("nail-agent-loop-"), new ThreadPoolExecutor.AbortPolicy());
        metrics.bindExecutorQueue("agent-loop", executor.getQueue());
        return executor;
    }

    /**
     * 接待工具专属池：把同步工具（Redis/DB 查询）与接待 worker 隔离，
     * 配合 {@code ReceptionToolRegistry} 的单次超时控制慢工具占用。
     * 过载拒绝（AbortPolicy）由注册表按失败处理，快速失败不空等。
     */
    @Bean(value = "nailReceptionToolExecutor", destroyMethod = "shutdown")
    public ExecutorService nailReceptionToolExecutor(ReceptionMetrics metrics) {
        ThreadPoolExecutor executor = new ThreadPoolExecutor(4, 8, 60L, TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(128), namedFactory("nail-tool-"), new ThreadPoolExecutor.AbortPolicy());
        metrics.bindExecutorQueue("tool", executor.getQueue());
        return executor;
    }

    private static ThreadFactory namedFactory(String prefix) {
        AtomicInteger sequence = new AtomicInteger();
        return task -> {
            Thread thread = new Thread(task, prefix + sequence.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
    }
}
