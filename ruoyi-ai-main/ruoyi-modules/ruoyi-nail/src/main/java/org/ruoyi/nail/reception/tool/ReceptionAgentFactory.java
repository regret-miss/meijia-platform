package org.ruoyi.nail.reception.tool;

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.service.tool.ToolErrorHandlerResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.common.chat.domain.vo.chat.ChatModelVo;
import org.ruoyi.common.chat.model.BudgetedChatModel;
import org.ruoyi.common.chat.model.ChatBudgetExceededException;
import org.ruoyi.common.chat.service.chat.IChatModelService;
import org.ruoyi.factory.ChatServiceFactory;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.service.ReceptionTenantModeService;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 接待 Agent 工厂（阶段 C）。
 *
 * <p>用 langchain4j {@code AiServices.builder(...)} 把 {@link ReceptionToolAgent} 接口与当前租户的
 * {@link ChatModel} 装配，缓存为可执行实例。工具循环由 AiServices 内部驱动（模型自主决定调用哪个工具）。</p>
 *
 * <p><strong>租户隔离</strong>：{@link #chat} 在调用前用 {@link ReceptionTenantContext} 设置租户，
 * finally 清理。工具方法内部从 ThreadLocal 读租户，模型无法伪造。</p>
 *
 * <p>缓存 key = {@code tenantId + "|" + modelName}。{@link #invalidate()} 用于配置变更后失效。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReceptionAgentFactory {

    private final ReceptionToolAdapter toolAdapter;
    private final ReceptionProperties properties;
    private final IChatModelService chatModelService;
    private final ChatServiceFactory chatServiceFactory;
    private final ReceptionTenantModeService tenantModeService;

    private final ConcurrentHashMap<String, ReceptionToolAgent> cache = new ConcurrentHashMap<>();

    /**
     * 驱动一次带工具的对话。系统规则由 {@link ReceptionToolAgent#chat} 的 @SystemMessage 固定，
     * 证据/上下文通过 context 参数动态注入。
     *
     * @param tenantId 租户
     * @param query    客户消息
     * @param context  门店资料与历史上下文（已脱敏）
     * @return 模型回复；配置不可用或调用失败返回 null
     */
    public record AgentChatOutcome(String reply, boolean handoffRequested, String handoffReason,
                                   List<String> toolOutputs) {
        public static AgentChatOutcome replyOnly(String reply) {
            return new AgentChatOutcome(reply, false, "", List.of());
        }
    }

    public String chat(String tenantId, String query, String context) {
        return chat(tenantId, query, context, null);
    }

    public String chat(String tenantId, String query, String context, Long conversationId) {
        AgentChatOutcome outcome = chatWithOutcome(tenantId, query, context, conversationId);
        return outcome == null ? null : outcome.reply();
    }

    public AgentChatOutcome chatWithOutcome(String tenantId, String query, String context, Long conversationId) {
        ReceptionToolAgent agent = getAgent(tenantId);
        if (agent == null) {
            return null;
        }
        ReceptionTenantContext.set(tenantId, conversationId);
        ToolErrorCounter.begin();
        try {
            String reply = agent.chat(query, context == null ? "" : context);
            String handoffReason = ReceptionTenantContext.handoffReason();
            List<String> outputs = ReceptionTenantContext.toolOutputs();
            return new AgentChatOutcome(reply, handoffReason != null, handoffReason == null ? "" : handoffReason,
                outputs);
        } catch (RuntimeException failure) {
            log.warn("ReceptionAgent chat 失败, tenantId={}", tenantId, failure);
            return null;
        } finally {
            ReceptionTenantContext.clear();
            ToolErrorCounter.clear();
        }
    }

    /**
     * 获取（或惰性创建）指定租户的 Agent 实例。
     */
    public ReceptionToolAgent getAgent(String tenantId) {
        if (!properties.isModelEnabled() || properties.isRulesOnly()) {
            return null;
        }
        if (tenantModeService.isRulesOnly(tenantId)) {
            return null;
        }
        String modelName = properties.getModelName();
        if (modelName == null || modelName.isBlank()) {
            return null;
        }
        String key = tenantId + "|" + modelName;
        return cache.computeIfAbsent(key, k -> buildAgent(tenantId, modelName));
    }

    /**
     * 强制失效缓存（模型配置变更后调用）。
     */
    public void invalidate() {
        cache.clear();
    }

    private ReceptionToolAgent buildAgent(String tenantId, String modelName) {
        ChatModelVo configuration = chatModelService.selectModelByName(modelName);
        if (configuration == null) {
            log.warn("ReceptionAgent: 模型配置不存在, modelName={}", modelName);
            return null;
        }
        try {
            ChatModel model = chatServiceFactory.getOriginalService(configuration.getProviderCode())
                .buildChatModel(configuration);
            // maxToolCallingRoundTrips：把 agentLoopMaxSteps 绑定到 langchain4j 工具循环，
            // 超出预算的循环由框架终止（否则只能依赖模型自行收敛，无法保证预算）
            ReceptionToolAgent agent = dev.langchain4j.service.AiServices.builder(ReceptionToolAgent.class)
                .chatModel(new BudgetedChatModel(model))
                .tools(toolAdapter)
                .maxToolCallingRoundTrips(properties.getAgentLoopMaxSteps())
                // 默认 ToolErrorHandler 会把异常文本喂回模型继续循环；预算超限必须直接终止。
                // 连续工具失败达到上限也直接终止——错误回喂只给模型有限的自纠机会，
                // 否则模型可能在预算内对同一故障工具反复重试，白白消耗 token。
                .toolExecutionErrorHandler((error, context) -> {
                    if (error instanceof ChatBudgetExceededException budget) {
                        throw budget;
                    }
                    int consecutive = ToolErrorCounter.record();
                    if (consecutive >= properties.getAgentLoopMaxConsecutiveToolErrors()) {
                        throw new ChatBudgetExceededException("连续工具失败 " + consecutive + " 次，超过上限 "
                            + properties.getAgentLoopMaxConsecutiveToolErrors());
                    }
                    return ToolErrorHandlerResult.text("Tool execution failed: " + error.getMessage());
                })
                .build();
            log.info("ReceptionAgent 已构建, tenantId={}, model={}", tenantId, modelName);
            return agent;
        } catch (RuntimeException failure) {
            log.error("ReceptionAgent 构建失败, tenantId={}, model={}", tenantId, modelName, failure);
            return null;
        }
    }

    /**
     * 单次 chat 调用的工具失败计数。
     *
     * <p>工具循环跑在专用池线程上，计数用 ThreadLocal 按调用隔离；
     * {@code chat} 在 finally 清理，防止中断场景把计数泄漏给下一个 run。</p>
     */
    private static final class ToolErrorCounter {
        private static final ThreadLocal<AtomicInteger> CURRENT = new ThreadLocal<>();

        static void begin() {
            CURRENT.set(new AtomicInteger());
        }

        /** 记录一次工具失败并返回连续失败次数；计数缺失（防御）时按 1 处理。 */
        static int record() {
            AtomicInteger counter = CURRENT.get();
            return counter == null ? 1 : counter.incrementAndGet();
        }

        static void clear() {
            CURRENT.remove();
        }
    }
}