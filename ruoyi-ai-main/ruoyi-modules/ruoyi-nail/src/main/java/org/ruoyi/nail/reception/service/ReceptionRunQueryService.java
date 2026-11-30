package org.ruoyi.nail.reception.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.reception.dto.ReceptionRunStepVo;
import org.ruoyi.nail.reception.dto.ReceptionRunVo;
import org.ruoyi.nail.reception.mapper.ReceptionRunMapper;
import org.ruoyi.nail.reception.mapper.ReceptionRunStepMapper;
import org.ruoyi.nail.reception.runtime.ReceptionRun;
import org.ruoyi.nail.reception.runtime.ReceptionRunStep;
import org.ruoyi.nail.shared.NailConstants;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ReceptionRunQueryService {
    private final ReceptionRunMapper runMapper;
    private final ReceptionRunStepMapper stepMapper;
    private final TenantFeatureGuard featureGuard;

    public ReceptionRunVo get(Long runId) {
        String tenantId = featureGuard.requireFeature(NailConstants.FEATURE_RECEPTION);
        ReceptionRun run = runMapper.selectOne(Wrappers.<ReceptionRun>lambdaQuery()
            .eq(ReceptionRun::getTenantId, tenantId).eq(ReceptionRun::getId, runId).last("limit 1"), false);
        if (run == null) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_RUN_NOT_FOUND);
        }
        var steps = stepMapper.selectList(Wrappers.<ReceptionRunStep>lambdaQuery()
                .eq(ReceptionRunStep::getTenantId, tenantId).eq(ReceptionRunStep::getRunId, runId)
                .orderByAsc(ReceptionRunStep::getStepNo))
            .stream().map(step -> ReceptionRunStepVo.builder().id(step.getId()).stepNo(step.getStepNo())
                .stepType(step.getStepType()).capability(step.getCapability()).toolName(step.getToolName())
                .inputSummary(step.getInputSummary()).outputSummary(step.getOutputSummary())
                .evidenceJson(step.getEvidenceJson()).status(step.getStatus()).latencyMs(step.getLatencyMs())
                .failureCode(step.getFailureCode()).createTime(step.getCreateTime()).build()).toList();
        return ReceptionRunVo.builder().id(run.getId()).conversationId(run.getConversationId())
            .inboundMessageId(run.getInboundMessageId()).requestId(run.getRequestId()).status(run.getStatus())
            .route(run.getRoute()).modelCode(run.getModelCode()).promptVersion(run.getPromptVersion())
            .startedTime(run.getStartedTime()).finishedTime(run.getFinishedTime()).latencyMs(run.getLatencyMs())
            .inputToken(run.getInputToken()).outputToken(run.getOutputToken())
            .estimatedCostCent(run.getEstimatedCostCent()).handoffTaskId(run.getHandoffTaskId())
            .failureCode(run.getFailureCode()).failureReason(run.getFailureReason()).traceId(run.getTraceId())
            .steps(steps).build();
    }
}
