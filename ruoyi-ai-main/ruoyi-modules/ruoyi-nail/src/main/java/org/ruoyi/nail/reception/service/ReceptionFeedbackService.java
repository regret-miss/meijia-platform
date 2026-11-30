package org.ruoyi.nail.reception.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.reception.ai.ReceptionContextAssembler;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.domain.NailChannelMessage;
import org.ruoyi.nail.reception.domain.NailReceptionFeedback;
import org.ruoyi.nail.reception.domain.NailReceptionFeedbackTransition;
import org.ruoyi.nail.reception.domain.NailReceptionRegressionCase;
import org.ruoyi.nail.reception.dto.CreateReceptionFeedbackRequest;
import org.ruoyi.nail.reception.dto.ReceptionFeedbackVo;
import org.ruoyi.nail.reception.dto.ReceptionRegressionCaseVo;
import org.ruoyi.nail.reception.dto.ResolveReceptionFeedbackRequest;
import org.ruoyi.nail.reception.mapper.NailChannelMessageMapper;
import org.ruoyi.nail.reception.mapper.NailReceptionFeedbackMapper;
import org.ruoyi.nail.reception.mapper.NailReceptionFeedbackTransitionMapper;
import org.ruoyi.nail.reception.mapper.NailReceptionRegressionCaseMapper;
import org.ruoyi.nail.reception.mapper.ReceptionRunMapper;
import org.ruoyi.nail.reception.mapper.ReceptionRunStepMapper;
import org.ruoyi.nail.reception.observability.ReceptionMetrics;
import org.ruoyi.nail.reception.runtime.ReceptionRun;
import org.ruoyi.nail.reception.runtime.ReceptionRunStep;
import org.ruoyi.nail.shared.NailConstants;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.request.NailRequestIds;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ReceptionFeedbackService {
    private final NailReceptionFeedbackMapper feedbackMapper;
    private final NailReceptionFeedbackTransitionMapper transitionMapper;
    private final NailReceptionRegressionCaseMapper regressionMapper;
    private final ReceptionRunMapper runMapper;
    private final ReceptionRunStepMapper stepMapper;
    private final NailChannelMessageMapper messageMapper;
    private final TenantFeatureGuard featureGuard;
    private final NailOperatorProvider operatorProvider;
    private final ReceptionProperties properties;
    private final ReceptionMetrics metrics;
    private final ReceptionTenantModeService tenantModeService;

    public ReceptionFeedbackVo get(Long feedbackId) {
        return toVo(requireFeedback(requireTenant(), feedbackId));
    }

    @Transactional(rollbackFor = Exception.class)
    public ReceptionFeedbackVo record(Long runId, String requestId, CreateReceptionFeedbackRequest request) {
        String tenantId = requireTenant();
        String validRequestId = NailRequestIds.requireValid(requestId);
        String requestHash = ReceptionHashes.sha256("FEEDBACK_CREATE", String.valueOf(runId),
            request.correctedReply(), request.reasonCategory(), request.rootCause(), request.resolutionAction(),
            request.note());
        NailReceptionFeedback replay = findByRequest(tenantId, validRequestId);
        if (replay != null) {
            requireHash(replay.getRequestHash(), requestHash);
            return toVo(replay);
        }
        ReceptionRun run = requireRun(tenantId, runId);
        NailChannelMessage inbound = requireMessage(tenantId, run.getInboundMessageId(), "INBOUND");
        NailChannelMessage outbound = messageMapper.selectOne(Wrappers.<NailChannelMessage>lambdaQuery()
            .eq(NailChannelMessage::getTenantId, tenantId)
            .eq(NailChannelMessage::getReplyToMessageId, inbound.getId())
            .eq(NailChannelMessage::getDirection, "OUTBOUND").last("limit 1"), false);
        if (outbound == null) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_FEEDBACK_INVALID,
                "该运行没有可修正的自动回复");
        }
        List<ReceptionRunStep> steps = stepMapper.selectList(Wrappers.<ReceptionRunStep>lambdaQuery()
            .eq(ReceptionRunStep::getTenantId, tenantId).eq(ReceptionRunStep::getRunId, runId)
            .orderByAsc(ReceptionRunStep::getStepNo));
        String evidenceJson = steps.stream().map(ReceptionRunStep::getEvidenceJson)
            .filter(value -> value != null && !value.isBlank() && !"[]".equals(value))
            .findFirst().orElse("[]");
        Date now = new Date();
        NailReceptionFeedback feedback = new NailReceptionFeedback();
        feedback.setTenantId(tenantId);
        feedback.setRequestId(validRequestId);
        feedback.setRequestHash(requestHash);
        feedback.setRunId(runId);
        feedback.setInboundMessageId(inbound.getId());
        feedback.setOutboundMessageId(outbound.getId());
        feedback.setQuestionMasked(mask(inbound.getContent()));
        feedback.setOriginalReplyMasked(mask(outbound.getContent()));
        feedback.setCorrectedReplyMasked(mask(request.correctedReply().trim()));
        feedback.setReasonCategory(request.reasonCategory().trim());
        feedback.setRootCause(request.rootCause());
        feedback.setResolutionAction(request.resolutionAction());
        feedback.setRoute(run.getRoute());
        feedback.setPolicyResult(run.getStatus() + (run.getFailureCode().isBlank() ? "" : ":" + run.getFailureCode()));
        feedback.setKnowledgeEvidenceJson(evidenceJson);
        feedback.setStatus("CONFIRMED");
        feedback.setResolutionNote(mask(request.note()));
        feedback.setOperatorId(operatorProvider.currentUserId());
        feedback.setReviewedBy(operatorProvider.currentUserId());
        feedback.setReviewedTime(now);
        feedback.setExpiresTime(Date.from(now.toInstant().plus(properties.getFeedbackContentRetention())));
        feedbackMapper.insert(feedback);
        metrics.event("human_correction_recorded", tenantId);
        tenantModeService.recordQualityFailure(tenantId, "HUMAN_CORRECTION");
        return toVo(feedback);
    }

    @Transactional(rollbackFor = Exception.class)
    public ReceptionFeedbackVo resolve(Long feedbackId, String requestId,
                                       ResolveReceptionFeedbackRequest request) {
        String tenantId = requireTenant();
        String validRequestId = NailRequestIds.requireValid(requestId);
        String requestHash = ReceptionHashes.sha256("FEEDBACK_RESOLVE", String.valueOf(feedbackId),
            request.resolutionAction(), request.resolutionNote());
        NailReceptionFeedbackTransition replay = findTransition(tenantId, validRequestId);
        if (replay != null) {
            validateTransitionReplay(replay, feedbackId, "RESOLVE", requestHash);
            return toVo(requireFeedback(tenantId, feedbackId));
        }
        NailReceptionFeedback feedback = requireFeedback(tenantId, feedbackId);
        if (!"CONFIRMED".equals(feedback.getStatus())) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_FEEDBACK_STATE_INVALID);
        }
        Date now = new Date();
        int changed = feedbackMapper.update(null, Wrappers.<NailReceptionFeedback>lambdaUpdate()
            .eq(NailReceptionFeedback::getTenantId, tenantId).eq(NailReceptionFeedback::getId, feedbackId)
            .eq(NailReceptionFeedback::getStatus, "CONFIRMED")
            .set(NailReceptionFeedback::getStatus, "RESOLVED")
            .set(NailReceptionFeedback::getResolutionAction, request.resolutionAction())
            .set(NailReceptionFeedback::getResolutionNote, mask(request.resolutionNote()))
            .set(NailReceptionFeedback::getReviewedBy, operatorProvider.currentUserId())
            .set(NailReceptionFeedback::getReviewedTime, now).set(NailReceptionFeedback::getUpdateTime, now));
        if (changed != 1) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_FEEDBACK_STATE_INVALID);
        }
        recordTransition(tenantId, feedbackId, validRequestId, requestHash, "RESOLVE",
            "CONFIRMED", "RESOLVED", request.resolutionNote());
        metrics.event("human_correction_resolved", tenantId);
        return toVo(requireFeedback(tenantId, feedbackId));
    }

    @Transactional(rollbackFor = Exception.class)
    public ReceptionRegressionCaseVo promote(Long feedbackId, String requestId, String expectedRoute) {
        String tenantId = requireTenant();
        String validRequestId = NailRequestIds.requireValid(requestId);
        String requestHash = ReceptionHashes.sha256("FEEDBACK_PROMOTE", String.valueOf(feedbackId), expectedRoute);
        NailReceptionFeedbackTransition replay = findTransition(tenantId, validRequestId);
        if (replay != null) {
            validateTransitionReplay(replay, feedbackId, "PROMOTE_REGRESSION", requestHash);
            return toRegressionVo(requireRegression(tenantId, feedbackId));
        }
        NailReceptionFeedback feedback = requireFeedback(tenantId, feedbackId);
        if (!List.of("CONFIRMED", "RESOLVED").contains(feedback.getStatus())) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_FEEDBACK_STATE_INVALID);
        }
        NailReceptionRegressionCase existing = findRegression(tenantId, feedbackId);
        if (existing != null) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_REQUEST_CONFLICT);
        }
        Date now = new Date();
        NailReceptionRegressionCase regression = new NailReceptionRegressionCase();
        regression.setTenantId(tenantId);
        regression.setSourceFeedbackId(feedbackId);
        regression.setCaseKey(ReceptionHashes.sha256(feedback.getQuestionMasked(),
            feedback.getCorrectedReplyMasked(), expectedRoute));
        regression.setQuestionMasked(feedback.getQuestionMasked());
        regression.setExpectedReplyMasked(feedback.getCorrectedReplyMasked());
        regression.setExpectedRoute(expectedRoute);
        regression.setKnowledgeEvidenceJson(feedback.getKnowledgeEvidenceJson());
        regression.setRootCause(feedback.getRootCause());
        regression.setStatus("ACTIVE");
        regression.setApprovedBy(operatorProvider.currentUserId());
        regression.setApprovedTime(now);
        regressionMapper.insert(regression);
        feedbackMapper.update(null, Wrappers.<NailReceptionFeedback>lambdaUpdate()
            .eq(NailReceptionFeedback::getTenantId, tenantId).eq(NailReceptionFeedback::getId, feedbackId)
            .isNull(NailReceptionFeedback::getRegressionCaseId)
            .set(NailReceptionFeedback::getRegressionCaseId, regression.getId())
            .set(NailReceptionFeedback::getUpdateTime, now));
        recordTransition(tenantId, feedbackId, validRequestId, requestHash, "PROMOTE_REGRESSION",
            feedback.getStatus(), feedback.getStatus(), "加入审核回归集");
        metrics.event("feedback_promoted_to_regression", tenantId);
        return toRegressionVo(regression);
    }

    private void recordTransition(String tenantId, Long feedbackId, String requestId, String requestHash,
                                  String action, String from, String to, String reason) {
        NailReceptionFeedbackTransition transition = new NailReceptionFeedbackTransition();
        transition.setTenantId(tenantId);
        transition.setFeedbackId(feedbackId);
        transition.setRequestId(requestId);
        transition.setRequestHash(requestHash);
        transition.setAction(action);
        transition.setFromStatus(from);
        transition.setToStatus(to);
        transition.setOperatorId(operatorProvider.currentUserId());
        transition.setReason(mask(reason));
        transitionMapper.insert(transition);
    }

    private ReceptionRun requireRun(String tenantId, Long runId) {
        ReceptionRun run = runMapper.selectOne(Wrappers.<ReceptionRun>lambdaQuery()
            .eq(ReceptionRun::getTenantId, tenantId).eq(ReceptionRun::getId, runId).last("limit 1"), false);
        if (run == null) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_RUN_NOT_FOUND);
        }
        return run;
    }

    private NailChannelMessage requireMessage(String tenantId, Long messageId, String direction) {
        NailChannelMessage message = messageMapper.selectOne(Wrappers.<NailChannelMessage>lambdaQuery()
            .eq(NailChannelMessage::getTenantId, tenantId).eq(NailChannelMessage::getId, messageId)
            .eq(NailChannelMessage::getDirection, direction).last("limit 1"), false);
        if (message == null) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_MESSAGE_NOT_FOUND);
        }
        return message;
    }

    private NailReceptionFeedback requireFeedback(String tenantId, Long feedbackId) {
        NailReceptionFeedback feedback = feedbackMapper.selectOne(Wrappers.<NailReceptionFeedback>lambdaQuery()
            .eq(NailReceptionFeedback::getTenantId, tenantId).eq(NailReceptionFeedback::getId, feedbackId)
            .last("limit 1"), false);
        if (feedback == null) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_FEEDBACK_NOT_FOUND);
        }
        return feedback;
    }

    private NailReceptionFeedback findByRequest(String tenantId, String requestId) {
        return feedbackMapper.selectOne(Wrappers.<NailReceptionFeedback>lambdaQuery()
            .eq(NailReceptionFeedback::getTenantId, tenantId)
            .eq(NailReceptionFeedback::getRequestId, requestId).last("limit 1"), false);
    }

    private NailReceptionFeedbackTransition findTransition(String tenantId, String requestId) {
        return transitionMapper.selectOne(Wrappers.<NailReceptionFeedbackTransition>lambdaQuery()
            .eq(NailReceptionFeedbackTransition::getTenantId, tenantId)
            .eq(NailReceptionFeedbackTransition::getRequestId, requestId).last("limit 1"), false);
    }

    private NailReceptionRegressionCase findRegression(String tenantId, Long feedbackId) {
        return regressionMapper.selectOne(Wrappers.<NailReceptionRegressionCase>lambdaQuery()
            .eq(NailReceptionRegressionCase::getTenantId, tenantId)
            .eq(NailReceptionRegressionCase::getSourceFeedbackId, feedbackId).last("limit 1"), false);
    }

    private NailReceptionRegressionCase requireRegression(String tenantId, Long feedbackId) {
        NailReceptionRegressionCase regression = findRegression(tenantId, feedbackId);
        if (regression == null) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_FEEDBACK_NOT_FOUND);
        }
        return regression;
    }

    private static void validateTransitionReplay(NailReceptionFeedbackTransition replay, Long feedbackId,
                                                 String action, String hash) {
        if (!feedbackId.equals(replay.getFeedbackId()) || !action.equals(replay.getAction())
            || !hash.equals(replay.getRequestHash())) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_REQUEST_CONFLICT);
        }
    }

    private static void requireHash(String actual, String expected) {
        if (!expected.equals(actual)) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_REQUEST_CONFLICT);
        }
    }

    private String requireTenant() {
        return featureGuard.requireFeature(NailConstants.FEATURE_RECEPTION);
    }

    private static String mask(String value) {
        String masked = ReceptionContextAssembler.mask(value == null ? "" : value.trim());
        return masked.length() <= 4000 ? masked : masked.substring(0, 4000);
    }

    private static ReceptionFeedbackVo toVo(NailReceptionFeedback feedback) {
        return ReceptionFeedbackVo.builder().id(feedback.getId()).runId(feedback.getRunId())
            .inboundMessageId(feedback.getInboundMessageId()).outboundMessageId(feedback.getOutboundMessageId())
            .questionMasked(feedback.getQuestionMasked()).originalReplyMasked(feedback.getOriginalReplyMasked())
            .correctedReplyMasked(feedback.getCorrectedReplyMasked()).reasonCategory(feedback.getReasonCategory())
            .rootCause(feedback.getRootCause()).resolutionAction(feedback.getResolutionAction())
            .route(feedback.getRoute()).policyResult(feedback.getPolicyResult())
            .knowledgeEvidenceJson(feedback.getKnowledgeEvidenceJson()).status(feedback.getStatus())
            .resolutionNote(feedback.getResolutionNote()).regressionCaseId(feedback.getRegressionCaseId())
            .operatorId(feedback.getOperatorId()).reviewedBy(feedback.getReviewedBy())
            .reviewedTime(feedback.getReviewedTime()).expiresTime(feedback.getExpiresTime())
            .createTime(feedback.getCreateTime()).updateTime(feedback.getUpdateTime()).build();
    }

    private static ReceptionRegressionCaseVo toRegressionVo(NailReceptionRegressionCase item) {
        return ReceptionRegressionCaseVo.builder().id(item.getId()).sourceFeedbackId(item.getSourceFeedbackId())
            .caseKey(item.getCaseKey()).questionMasked(item.getQuestionMasked())
            .expectedReplyMasked(item.getExpectedReplyMasked()).expectedRoute(item.getExpectedRoute())
            .knowledgeEvidenceJson(item.getKnowledgeEvidenceJson()).rootCause(item.getRootCause())
            .status(item.getStatus()).approvedBy(item.getApprovedBy()).approvedTime(item.getApprovedTime())
            .createTime(item.getCreateTime()).build();
    }
}
