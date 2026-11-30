package org.ruoyi.agent.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Supervisor Agent 护栏配置。前缀：agent.supervisor
 *
 * <p>默认值即为生效的护栏水位：无超时的 supervisor.invoke 在子 Agent 死循环或
 * 供应商挂起时会无限占用线程并让 SSE 永不结束。</p>
 *
 * <p>配置示例：</p>
 * <pre>
 * agent:
 *   supervisor:
 *     timeout: 180s          # 单次 invoke 总超时，超时后向客户端发错误并关闭 SSE
 *     max-agents-invocations: 10   # 原生 agentic 编排的子 Agent 调用次数上限
 * </pre>
 */
@Data
@ConfigurationProperties(prefix = "agent.supervisor")
public class SupervisorGuardProperties {

    /** 单次 supervisor.invoke 总超时。到点后客户端收到错误提示，后台任务随其自然结束。 */
    private Duration timeout = Duration.ofSeconds(180);

    /** supervisor 编排的原生子 Agent 调用次数上限（langchain4j-agentic maxAgentsInvocations）。 */
    private int maxAgentsInvocations = 10;
}
