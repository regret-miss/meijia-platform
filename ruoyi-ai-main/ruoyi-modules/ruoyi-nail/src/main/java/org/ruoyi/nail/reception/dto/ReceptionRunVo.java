package org.ruoyi.nail.reception.dto;

import lombok.Builder;

import java.util.Date;
import java.util.List;

@Builder
public record ReceptionRunVo(Long id, Long conversationId, Long inboundMessageId, String requestId,
                             String status, String route, String modelCode, String promptVersion,
                             Date startedTime, Date finishedTime, Long latencyMs, Integer inputToken,
                             Integer outputToken, Integer estimatedCostCent, Long handoffTaskId,
                             String failureCode, String failureReason, String traceId,
                             List<ReceptionRunStepVo> steps) {
}
