package org.ruoyi.nail.reception.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.domain.NailHandoffTask;
import org.ruoyi.nail.reception.mapper.NailHandoffTaskMapper;
import org.springframework.stereotype.Service;

import java.util.Date;

/**
 * 简化版转人工任务服务（阶段 C）。
 *
 * <p>封装原有 {@code ReceptionProcessingService.createHandoff} 中那段 60 行的核心逻辑，
 * 抽成独立可调用方法，供工具调用路径（{@code ReceptionToolAdapter.createHandoffTask}）使用。</p>
 *
 * <p>职责单一：把"AI 自主决定转人工"这件事落库。完整的事务/审计/最近消息汇总仍由
 * {@code ReceptionProcessingService} 在主流程中提供。</p>
 */
@Service
@RequiredArgsConstructor
public class HandoffTaskService {

    private final NailHandoffTaskMapper handoffMapper;
    private final ReceptionProperties receptionProperties;

    /**
     * 创建一个最小化的转人工任务（仅 reason + requestId），返回任务 ID。
     * 不传 conversationId/sourceMessageId —— 由调用方在后续流程中补齐（如有）。
     */
    public Long createSimpleHandoff(String tenantId, String reason, String requestId) {
        return createHandoff(tenantId, null, null, null, reason, requestId);
    }

    public Long createHandoff(String tenantId, Long conversationId, Long customerId, Long sourceMessageId,
                              String reason, String requestId) {
        NailHandoffTask task = new NailHandoffTask();
        task.setTenantId(tenantId);
        task.setConversationId(conversationId);
        task.setCustomerId(customerId);
        task.setSourceMessageId(sourceMessageId);
        task.setRequestId(requestId);
        task.setRequestHash(ReceptionHashes.sha256("agent-handoff", reason == null ? "" : reason));
        task.setTriggerType("AGENT_INITIATED");
        task.setReason(reason == null ? "AI 主动转人工" : reason);
        task.setSummaryJson("{\"agentInitiated\":true}");
        task.setRecentMessagesJson("[]");
        task.setToolsJson("[]");
        task.setStatus("OPEN");
        task.setFirstResponseDeadline(Date.from(new Date().toInstant().plus(
            receptionProperties.getHandoffFirstResponseSla())));
        task.setEscalationLevel(0);
        task.setResolutionNote("");
        task.setCloseReason("");
        handoffMapper.insert(task);
        return task.getId();
    }
}