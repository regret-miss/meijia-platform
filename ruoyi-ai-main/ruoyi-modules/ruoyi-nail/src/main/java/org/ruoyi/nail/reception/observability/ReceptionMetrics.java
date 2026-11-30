package org.ruoyi.nail.reception.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 接待业务指标（阶段 E）。
 *
 * <p>在原有技术指标（队列/活跃/耗时）基础上，新增<strong>五类业务指标</strong>：</p>
 * <ul>
 *   <li>效果：意图命中率、转人工率</li>
 *   <li>质量：输出拒绝率、置信度分布</li>
 *   <li>成本：单轮 token、单轮估算成本</li>
 *   <li>安全：敏感词命中、模型降级次数</li>
 *   <li>链路：阶段 A/B 的关键事件</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
public class ReceptionMetrics {
    private static final String UNKNOWN_TENANT = "unknown";
    private final MeterRegistry registry;

    // ===== 原有技术指标（保留） =====
    public void event(String event, String tenantId) {
        event(event, tenantId, 1D);
    }

    public void event(String event, String tenantId, double count) {
        if (count > 0D) {
            registry.counter("nail.reception.events", "event", event, "tenant", tenant(tenantId))
                .increment(count);
        }
    }

    public void duration(String phase, String tenantId, long elapsedNanos) {
        registry.timer("nail.reception.duration", "phase", phase, "tenant", tenant(tenantId))
            .record(Duration.ofNanos(Math.max(0L, elapsedNanos)));
    }

    /** 绑定后返回的 gauge 句柄；状态淘汰时必须用 {@link #unbindTenantState} 注销，防止指标基数泄漏。 */
    public TenantStateGauges bindTenantState(String tenantId, AtomicInteger queued, AtomicInteger active) {
        String tenant = tenant(tenantId);
        Gauge queueDepth = Gauge.builder("nail.reception.tenant.queue.depth", queued, AtomicInteger::get)
            .tag("tenant", tenant).register(registry);
        Gauge running = Gauge.builder("nail.reception.tenant.active", active, AtomicInteger::get)
            .tag("tenant", tenant).register(registry);
        return new TenantStateGauges(queueDepth, running);
    }

    /** 注销租户状态 gauge。SimpleMeterRegistry 等不支持移除的实现下静默忽略（仅影响测试环境回收）。 */
    public void unbindTenantState(TenantStateGauges gauges) {
        if (gauges == null) {
            return;
        }
        try {
            registry.remove(gauges.queueDepth());
            registry.remove(gauges.active());
        } catch (RuntimeException unsupported) {
            // 允许指标注册表实现不支持移除（如 SimpleMeterRegistry）
        }
    }

    public record TenantStateGauges(Gauge queueDepth, Gauge active) {
    }

    public void bindExecutorQueue(String executor, BlockingQueue<Runnable> queue) {
        Gauge.builder("nail.reception.executor.queue.depth", queue, BlockingQueue::size)
            .tag("executor", executor).register(registry);
        Gauge.builder("nail.reception.executor.queue.remaining", queue, BlockingQueue::remainingCapacity)
            .tag("executor", executor).register(registry);
    }

    // ===== 阶段 E：业务指标 =====

    /** 效果：每条 INBOUND 消息进来时调用一次，按来源计数。 */
    public void recordInbound(String tenantId, String route) {
        // route: keyword | classifier | rag | tool | runtime_error
        Counter.builder("nail.reception.business.inbound")
            .description("接待消息入口计数（按路由来源）")
            .tag("tenant", tenant(tenantId))
            .tag("route", route == null ? "unknown" : route)
            .register(registry).increment();
    }

    /** 效果：是否转人工。 */
    public void recordHandoff(String tenantId, String trigger) {
        Counter.builder("nail.reception.business.handoff")
            .description("转人工触发计数")
            .tag("tenant", tenant(tenantId))
            .tag("trigger", trigger == null ? "unknown" : trigger)
            .register(registry).increment();
    }

    /** 质量：模型输出被 OutputValidator 拒绝时调用。 */
    public void recordOutputRejected(String tenantId, String failureCode) {
        Counter.builder("nail.reception.business.output_rejected")
            .description("模型输出校验拒绝计数")
            .tag("tenant", tenant(tenantId))
            .tag("reason", failureCode == null ? "unknown" : failureCode)
            .register(registry).increment();
    }

    /** 质量：模型生成时的真实置信度分布。 */
    public void recordConfidence(String tenantId, double confidence) {
        DistributionSummary.builder("nail.reception.business.confidence")
            .description("模型生成回答的置信度分布")
            .tag("tenant", tenant(tenantId))
            .baseUnit("score")
            .register(registry).record(Math.max(0.0D, Math.min(1.0D, confidence)));
    }

    /** 成本：单轮 token 用量（input + output 分别记录）。 */
    public void recordTokenUsage(String tenantId, String modelName, int inputTokens, int outputTokens) {
        if (inputTokens > 0) {
            DistributionSummary.builder("nail.reception.business.tokens.input")
                .description("模型输入 token 数")
                .tag("tenant", tenant(tenantId))
                .tag("model", modelName == null ? "unknown" : modelName)
                .baseUnit("tokens")
                .register(registry).record(inputTokens);
        }
        if (outputTokens > 0) {
            DistributionSummary.builder("nail.reception.business.tokens.output")
                .description("模型输出 token 数")
                .tag("tenant", tenant(tenantId))
                .tag("model", modelName == null ? "unknown" : modelName)
                .baseUnit("tokens")
                .register(registry).record(outputTokens);
        }
    }

    /** 成本：单轮估算成本（分）。 */
    public void recordCost(String tenantId, String modelName, double costCent) {
        if (costCent > 0) {
            DistributionSummary.builder("nail.reception.business.cost")
                .description("单轮估算成本（分）")
                .tag("tenant", tenant(tenantId))
                .tag("model", modelName == null ? "unknown" : modelName)
                .baseUnit("cent")
                .register(registry).record(costCent);
        }
    }

    /** 安全：敏感词命中（不需要走模型即可识别）。 */
    public void recordSensitiveHit(String tenantId) {
        Counter.builder("nail.reception.business.sensitive_hit")
            .description("敏感词命中计数")
            .tag("tenant", tenant(tenantId))
            .register(registry).increment();
    }

    /** 链路：阶段 A 分类器调用情况（成功/失败/拒绝）。 */
    public void recordClassifierOutcome(String tenantId, String outcome) {
        Counter.builder("nail.reception.business.intent_classifier")
            .description("意图分类器调用结果")
            .tag("tenant", tenant(tenantId))
            .tag("outcome", outcome) // success | low_confidence | parse_error | exception | disabled
            .register(registry).increment();
    }

    /** 链路：阶段 B 多轮上下文加载情况。 */
    public void recordContextLoaded(String tenantId, int turnCount) {
        if (turnCount > 0) {
            DistributionSummary.builder("nail.reception.business.context_turns")
                .description("加载的多轮上下文轮数")
                .tag("tenant", tenant(tenantId))
                .baseUnit("turns")
                .register(registry).record(turnCount);
        }
    }

    /** 效果：阶段 A/B 单轮总耗时。 */
    public void recordDecisionLatency(String tenantId, String outcome, long latencyMs) {
        Timer.builder("nail.reception.business.decision_latency")
            .description("单轮决策耗时（毫秒）")
            .tag("tenant", tenant(tenantId))
            .tag("outcome", outcome) // reply | handoff | error
            .publishPercentiles(0.5, 0.95, 0.99)
            .register(registry).record(Duration.ofMillis(Math.max(0L, latencyMs)));
    }

    private static String tenant(String tenantId) {
        return tenantId == null || tenantId.isBlank() ? UNKNOWN_TENANT : tenantId;
    }
}