package org.ruoyi.nail.reception.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.domain.NailDataSubjectRequest;
import org.ruoyi.nail.reception.dto.DataSubjectAuditVo;
import org.ruoyi.nail.reception.dto.DataSubjectExportVo;
import org.ruoyi.nail.reception.dto.ReceptionRetentionPolicyVo;
import org.ruoyi.nail.reception.lock.ReceptionConversationLockExecutor;
import org.ruoyi.nail.reception.mapper.NailDataSubjectRequestMapper;
import org.ruoyi.nail.reception.mapper.ReceptionPrivacyDataMapper;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.request.NailRequestIds;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;
import org.ruoyi.nail.shared.NailConstants;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class ReceptionPrivacyService {
    private static final String EXPORT = "EXPORT";
    private static final String ERASE = "ERASE";

    private final NailDataSubjectRequestMapper requestMapper;
    private final ReceptionPrivacyDataMapper dataMapper;
    private final ReceptionConversationLockExecutor lockExecutor;
    private final ReceptionProperties properties;
    private final NailOperatorProvider operatorProvider;
    private final TenantFeatureGuard featureGuard;
    private final ObjectMapper objectMapper;

    @Transactional(rollbackFor = Exception.class)
    public DataSubjectExportVo export(Long channelUserId, String requestId, String reason) {
        String tenantId = requireTenant();
        String validRequestId = NailRequestIds.requireValid(requestId);
        String normalizedReason = normalizeReason(reason);
        String requestHash = ReceptionHashes.sha256(EXPORT, String.valueOf(channelUserId), normalizedReason);
        return lockExecutor.execute(lockKey(tenantId, channelUserId),
            () -> doExport(tenantId, channelUserId, validRequestId, requestHash, normalizedReason));
    }

    @Transactional(rollbackFor = Exception.class)
    public DataSubjectAuditVo erase(Long channelUserId, String requestId, String reason) {
        String tenantId = requireTenant();
        String validRequestId = NailRequestIds.requireValid(requestId);
        String normalizedReason = normalizeReason(reason);
        String requestHash = ReceptionHashes.sha256(ERASE, String.valueOf(channelUserId), normalizedReason);
        return lockExecutor.execute(lockKey(tenantId, channelUserId),
            () -> doErase(tenantId, channelUserId, validRequestId, requestHash, normalizedReason));
    }

    public DataSubjectAuditVo getAudit(Long auditId) {
        return auditVo(requireRequest(requireTenant(), auditId));
    }

    public DataSubjectExportVo getExport(Long auditId) {
        NailDataSubjectRequest request = requireRequest(requireTenant(), auditId);
        requireType(request, EXPORT);
        return exportVo(request);
    }

    public ReceptionRetentionPolicyVo retentionPolicy() {
        return ReceptionRetentionPolicyVo.builder()
            .rawPayloadRetention(properties.getRawPayloadRetention().toString())
            .messageContentRetention(properties.getMessageContentRetention().toString())
            .handoffContentRetention(properties.getHandoffContentRetention().toString())
            .runAuditRetention(properties.getRunAuditRetention().toString())
            .feedbackContentRetention(properties.getFeedbackContentRetention().toString())
            .exportSnapshotRetention(properties.getPrivacyExportTtl().toString())
            .complianceSummaryRetention("INDEFINITE_IRREVERSIBLE_SUMMARY").build();
    }

    private DataSubjectExportVo doExport(String tenantId, Long channelUserId, String requestId,
                                         String requestHash, String reason) {
        NailDataSubjectRequest replay = findByRequest(tenantId, requestId);
        if (replay != null) {
            validateReplay(replay, channelUserId, EXPORT, requestHash);
            return exportVo(replay);
        }
        Map<String, Object> channelUser = requireSubject(tenantId, channelUserId);
        Map<String, Object> snapshot = exportSnapshot(tenantId, channelUserId, channelUser);
        String resultJson = json(snapshot);
        Date now = new Date();
        NailDataSubjectRequest record = baseRecord(tenantId, channelUserId, requestId, requestHash,
            EXPORT, subjectHash(tenantId, channelUser), reason, now);
        record.setResultJson(resultJson);
        record.setResourceCountsJson(json(resourceCounts(snapshot)));
        record.setEvidenceHash(ReceptionHashes.sha256("privacy-export", record.getSubjectHash(), resultJson));
        record.setExpiresTime(Date.from(now.toInstant().plus(properties.getPrivacyExportTtl())));
        requestMapper.insert(record);
        return exportVo(record);
    }

    private DataSubjectAuditVo doErase(String tenantId, Long channelUserId, String requestId,
                                       String requestHash, String reason) {
        NailDataSubjectRequest replay = findByRequest(tenantId, requestId);
        if (replay != null) {
            validateReplay(replay, channelUserId, ERASE, requestHash);
            return auditVo(replay);
        }
        Map<String, Object> channelUser = requireSubject(tenantId, channelUserId);
        String subjectHash = subjectHash(tenantId, channelUser);
        Map<String, Object> before = exportSnapshot(tenantId, channelUserId, channelUser);
        String evidenceHash = ReceptionHashes.sha256("privacy-erasure-evidence", subjectHash, json(before));

        LinkedHashMap<String, Integer> counts = new LinkedHashMap<>();
        counts.put("regressionCases", dataMapper.deleteRegressionCases(tenantId, channelUserId));
        counts.put("feedbackTransitions", dataMapper.deleteFeedbackTransitions(tenantId, channelUserId));
        counts.put("feedback", dataMapper.deleteFeedback(tenantId, channelUserId));
        counts.put("runSteps", dataMapper.deleteRunSteps(tenantId, channelUserId));
        counts.put("runs", dataMapper.deleteRuns(tenantId, channelUserId));
        counts.put("conversationTransitions", dataMapper.deleteConversationTransitions(tenantId, channelUserId));
        counts.put("draftTransitions", dataMapper.deleteDraftTransitions(tenantId, channelUserId));
        counts.put("appointmentDrafts", dataMapper.deleteDrafts(tenantId, channelUserId));
        counts.put("handoffs", dataMapper.deleteHandoffs(tenantId, channelUserId));
        counts.put("messages", dataMapper.deleteMessages(tenantId, channelUserId));
        counts.put("conversations", dataMapper.deleteConversations(tenantId, channelUserId));
        counts.put("appointmentsRedacted", dataMapper.scrubAppointments(tenantId, channelUserId));
        counts.put("appointmentTransitionsRedacted",
            dataMapper.scrubAppointmentTransitions(tenantId, channelUserId));
        counts.put("checkinsRedacted", dataMapper.scrubCheckins(tenantId, channelUserId));
        counts.put("touchTasksRedacted", dataMapper.scrubTouchTasks(tenantId, channelUserId));
        counts.put("waitlistsCancelled", dataMapper.cancelWaitlists(tenantId, channelUserId));
        counts.put("customersAnonymized", dataMapper.anonymizeCustomers(tenantId, channelUserId));
        counts.put("priorExportSnapshotsRemoved", dataMapper.clearPriorExports(tenantId, channelUserId));
        counts.put("channelIdentitiesAnonymized",
            dataMapper.anonymizeChannelUser(tenantId, channelUserId, subjectHash));
        counts.put("attachmentObjectsRemoved", 0);
        counts.put("ocrArtifactsRemoved", 0);
        counts.put("customerVectorsRemoved", 0);
        counts.put("retrievalCacheEntriesRemoved", 0);

        Date now = new Date();
        NailDataSubjectRequest record = baseRecord(tenantId, channelUserId, requestId, requestHash,
            ERASE, subjectHash, reason, now);
        record.setResourceCountsJson(json(counts));
        record.setEvidenceHash(evidenceHash);
        requestMapper.insert(record);
        return auditVo(record);
    }

    private Map<String, Object> exportSnapshot(String tenantId, Long channelUserId,
                                               Map<String, Object> channelUser) {
        LinkedHashMap<String, Object> data = new LinkedHashMap<>();
        data.put("channelIdentity", channelUser);
        data.put("customerProfiles", dataMapper.selectCustomers(tenantId, channelUserId));
        data.put("conversations", dataMapper.selectConversations(tenantId, channelUserId));
        data.put("messages", dataMapper.selectMessages(tenantId, channelUserId));
        data.put("handoffs", dataMapper.selectHandoffs(tenantId, channelUserId));
        data.put("receptionRuns", dataMapper.selectRuns(tenantId, channelUserId));
        data.put("receptionRunSteps", dataMapper.selectRunSteps(tenantId, channelUserId));
        data.put("receptionFeedback", dataMapper.selectFeedback(tenantId, channelUserId));
        data.put("feedbackTransitions", dataMapper.selectFeedbackTransitions(tenantId, channelUserId));
        data.put("regressionCases", dataMapper.selectRegressionCases(tenantId, channelUserId));
        data.put("appointmentDrafts", dataMapper.selectDrafts(tenantId, channelUserId));
        data.put("appointments", dataMapper.selectAppointments(tenantId, channelUserId));
        data.put("waitlists", dataMapper.selectWaitlists(tenantId, channelUserId));
        data.put("touchTasks", dataMapper.selectTouchTasks(tenantId, channelUserId));
        data.put("attachmentObjects", List.of());
        data.put("ocrArtifacts", List.of());
        data.put("customerVectors", List.of());
        return data;
    }

    private static Map<String, Integer> resourceCounts(Map<String, Object> snapshot) {
        LinkedHashMap<String, Integer> counts = new LinkedHashMap<>();
        snapshot.forEach((key, value) -> counts.put(key, value instanceof List<?> list ? list.size() : 1));
        return counts;
    }

    private Map<String, Object> requireSubject(String tenantId, Long channelUserId) {
        if (channelUserId == null || channelUserId <= 0) {
            throw new NailBusinessException(NailErrorCode.DATA_SUBJECT_NOT_FOUND);
        }
        Map<String, Object> subject = dataMapper.selectChannelUser(tenantId, channelUserId);
        if (subject == null || subject.isEmpty()) {
            throw new NailBusinessException(NailErrorCode.DATA_SUBJECT_NOT_FOUND);
        }
        return subject;
    }

    private NailDataSubjectRequest requireRequest(String tenantId, Long auditId) {
        NailDataSubjectRequest request = requestMapper.selectOne(Wrappers.<NailDataSubjectRequest>lambdaQuery()
            .eq(NailDataSubjectRequest::getTenantId, tenantId).eq(NailDataSubjectRequest::getId, auditId)
            .last("limit 1"), false);
        if (request == null) {
            throw new NailBusinessException(NailErrorCode.DATA_SUBJECT_REQUEST_NOT_FOUND);
        }
        return request;
    }

    private NailDataSubjectRequest findByRequest(String tenantId, String requestId) {
        return requestMapper.selectOne(Wrappers.<NailDataSubjectRequest>lambdaQuery()
            .eq(NailDataSubjectRequest::getTenantId, tenantId)
            .eq(NailDataSubjectRequest::getRequestId, requestId).last("limit 1"), false);
    }

    private NailDataSubjectRequest baseRecord(String tenantId, Long channelUserId, String requestId,
                                              String requestHash, String type, String subjectHash,
                                              String reason, Date now) {
        NailDataSubjectRequest record = new NailDataSubjectRequest();
        record.setTenantId(tenantId);
        record.setRequestId(requestId);
        record.setRequestHash(requestHash);
        record.setChannelUserId(channelUserId);
        record.setRequestType(type);
        record.setStatus("COMPLETED");
        record.setSubjectHash(subjectHash);
        record.setReason("sha256:" + ReceptionHashes.sha256(reason).substring(0, 32));
        record.setRequestedBy(operatorProvider.currentUserId());
        record.setCompletedTime(now);
        return record;
    }

    private static void validateReplay(NailDataSubjectRequest replay, Long channelUserId, String type,
                                       String requestHash) {
        if (!channelUserId.equals(replay.getChannelUserId()) || !type.equals(replay.getRequestType())
            || !requestHash.equals(replay.getRequestHash())) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_REQUEST_CONFLICT);
        }
    }

    private static void requireType(NailDataSubjectRequest request, String type) {
        if (!type.equals(request.getRequestType())) {
            throw new NailBusinessException(NailErrorCode.DATA_SUBJECT_REQUEST_NOT_FOUND);
        }
    }

    private static String subjectHash(String tenantId, Map<String, Object> channelUser) {
        return ReceptionHashes.sha256("data-subject", tenantId,
            String.valueOf(channelUser.getOrDefault("channel_code", channelUser.getOrDefault("channelCode",
                channelUser.getOrDefault("CHANNEL_CODE", "")))),
            String.valueOf(channelUser.getOrDefault("external_user_id",
                channelUser.getOrDefault("externalUserId", channelUser.getOrDefault("EXTERNAL_USER_ID", "")))));
    }

    private DataSubjectExportVo exportVo(NailDataSubjectRequest request) {
        if (request.getResultJson() == null || request.getExpiresTime() == null
            || !request.getExpiresTime().after(new Date()) || "EXPIRED".equals(request.getStatus())) {
            throw new NailBusinessException(NailErrorCode.DATA_SUBJECT_EXPORT_EXPIRED);
        }
        return DataSubjectExportVo.builder().requestId(request.getId()).subjectHash(request.getSubjectHash())
            .generatedTime(request.getCompletedTime()).expiresTime(request.getExpiresTime())
            .evidenceHash(request.getEvidenceHash()).dataJson(request.getResultJson()).build();
    }

    private static DataSubjectAuditVo auditVo(NailDataSubjectRequest request) {
        return DataSubjectAuditVo.builder().id(request.getId()).requestId(request.getRequestId())
            .channelUserId(request.getChannelUserId()).requestType(request.getRequestType())
            .status(request.getStatus()).subjectHash(request.getSubjectHash()).reason(request.getReason())
            .resourceCountsJson(request.getResourceCountsJson()).evidenceHash(request.getEvidenceHash())
            .requestedBy(request.getRequestedBy()).completedTime(request.getCompletedTime())
            .expiresTime(request.getExpiresTime()).createTime(request.getCreateTime()).build();
    }

    private String json(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("Unable to serialize privacy operation evidence", failure);
        }
    }

    private static String normalizeReason(String reason) {
        String value = reason == null ? "" : reason.trim();
        if (value.isEmpty() || value.length() > 500) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_INPUT_INVALID,
                "数据请求原因不能为空且不能超过500字");
        }
        return value;
    }

    private String requireTenant() {
        return featureGuard.requireFeature(NailConstants.FEATURE_RECEPTION);
    }

    private static String lockKey(String tenantId, Long channelUserId) {
        return "nail:reception:privacy:" + tenantId + ":" + channelUserId;
    }
}
