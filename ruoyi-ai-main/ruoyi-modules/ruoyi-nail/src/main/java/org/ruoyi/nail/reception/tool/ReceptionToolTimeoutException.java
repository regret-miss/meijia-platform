package org.ruoyi.nail.reception.tool;

/**
 * 工具调用超时/被拒绝异常（Codex timeout_ms 模式）。
 *
 * <p>语义：工具在声明时限内没有产出，视为工具失败——</p>
 * <ul>
 *   <li>路由（关键词/兜底）路径：冒泡到运行时统一转人工，不把"慢"伪装成"没有数据"；</li>
 *   <li>Agent 循环路径：被 {@code ReceptionAgentFactory} 的错误处理器计入连续失败计数，
 *       达到上限即终止循环，防止模型对同一慢工具反复重试烧预算。</li>
 * </ul>
 */
public class ReceptionToolTimeoutException extends RuntimeException {

    private final ReceptionCapability capability;

    public ReceptionToolTimeoutException(ReceptionCapability capability, String message) {
        super(message);
        this.capability = capability;
    }

    public ReceptionCapability capability() {
        return capability;
    }
}