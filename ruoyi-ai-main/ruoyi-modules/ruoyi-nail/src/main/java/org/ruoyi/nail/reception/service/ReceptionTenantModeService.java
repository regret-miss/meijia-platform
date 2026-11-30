package org.ruoyi.nail.reception.service;

import cn.hutool.core.util.IdUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.domain.NailReceptionTenantMode;
import org.ruoyi.nail.reception.domain.NailReceptionTenantModeTransition;
import org.ruoyi.nail.reception.dto.ReceptionTenantModeVo;
import org.ruoyi.nail.reception.mapper.NailReceptionTenantModeMapper;
import org.ruoyi.nail.reception.mapper.NailReceptionTenantModeTransitionMapper;
import org.ruoyi.nail.reception.observability.ReceptionMetrics;
import org.ruoyi.nail.shared.NailConstants;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.request.NailRequestIds;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Date;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Service
@RequiredArgsConstructor
public class ReceptionTenantModeService {
    public static final String NORMAL = "NORMAL";
    public static final String RULES_ONLY = "RULES_ONLY";

    private final NailReceptionTenantModeMapper modeMapper;
    private final NailReceptionTenantModeTransitionMapper transitionMapper;
    private final ReceptionProperties properties;
    private final TenantFeatureGuard featureGuard;
    private final NailOperatorProvider operatorProvider;
    private final ReceptionMetrics metrics;
    private final ConcurrentHashMap<String, CachedMode> cache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, CachedAssignee> assigneeCache = new ConcurrentHashMap<>();

    /** 接管首响超时的升级对象：租户配置优先；未配置返回 null，由调用方回退全局配置。 */
    public Long escalationAssignee(String tenantId) {
        CachedAssignee cached = assigneeCache.get(tenantId);
        long now = System.nanoTime();
        if (cached != null && cached.expiresAtNanos() > now) {
            return cached.assigneeId();
        }
        try {
            Long assigneeId = modeOrDefault(tenantId).getEscalationAssigneeId();
            assigneeCache.put(tenantId, new CachedAssignee(assigneeId,
                now + properties.getTenantModeCacheTtl().toNanos()));
            return assigneeId;
        } catch (RuntimeException lookupFailure) {
            metrics.event("tenant_mode_lookup_failed", tenantId);
            log.warn("Tenant escalation assignee lookup failed; falling back to global config, tenantId={}",
                tenantId);
            return null;
        }
    }

    public ReceptionTenantModeVo current() {
        String tenantId = featureGuard.requireFeature(NailConstants.FEATURE_RECEPTION);
        return toVo(modeOrDefault(tenantId));
    }

    public boolean isRulesOnly(String tenantId) {
        CachedMode cached = cache.get(tenantId);
        long now = System.nanoTime();
        if (cached != null && cached.expiresAtNanos() > now) {
            return RULES_ONLY.equals(cached.mode());
        }
        try {
            String mode = modeOrDefault(tenantId).getMode();
            cache.put(tenantId, new CachedMode(mode,
                now + properties.getTenantModeCacheTtl().toNanos()));
            return RULES_ONLY.equals(mode);
        } catch (RuntimeException lookupFailure) {
            metrics.event("tenant_mode_lookup_failed", tenantId);
            log.warn("Reception tenant mode lookup failed; model disabled for tenant, tenantId={}, type={}",
                tenantId, lookupFailure.getClass().getSimpleName());
            return true;
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordModelFailure(String tenantId, String failureCode) {
        Date now = new Date();
        Date cutoff = Date.from(now.toInstant().minus(properties.getAutoDegradeWindow()));
        try {
            modeMapper.recordModelFailure(IdUtil.getSnowflakeNextId(), tenantId, cutoff, now);
            int changed = modeMapper.activateAutomaticRulesOnly(tenantId,
                properties.getAutoDegradeModelFailures(), "模型连续失败：" + safeCode(failureCode), now);
            cache.remove(tenantId);
            if (changed == 1) {
                NailReceptionTenantMode mode = modeMapper.selectMode(tenantId);
                recordTransition(tenantId, ReceptionHashes.stableRequestId("auto-rules", tenantId,
                        String.valueOf(mode.getFailureWindowStart().getTime())),
                    ReceptionHashes.sha256("AUTO_RULES_ONLY", tenantId,
                        String.valueOf(mode.getFailureWindowStart().getTime())), NORMAL, RULES_ONLY,
                    mode.getReason(), true, null);
                metrics.event("tenant_auto_degraded", tenantId);
            }
        } catch (DuplicateKeyException raced) {
            cache.remove(tenantId);
        } catch (RuntimeException persistenceFailure) {
            metrics.event("tenant_mode_record_failed", tenantId);
            log.warn("Reception model failure could not update tenant mode, tenantId={}, type={}", tenantId,
                persistenceFailure.getClass().getSimpleName());
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordModelSuccess(String tenantId) {
        try {
            modeMapper.recordModelSuccess(tenantId, new Date());
        } catch (RuntimeException persistenceFailure) {
            metrics.event("tenant_mode_record_failed", tenantId);
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordQualityFailure(String tenantId, String failureCode) {
        Date now = new Date();
        Date cutoff = Date.from(now.toInstant().minus(properties.getAutoDegradeQualityWindow()));
        try {
            modeMapper.recordQualityFailure(IdUtil.getSnowflakeNextId(), tenantId, cutoff, now);
            int changed = modeMapper.activateQualityRulesOnly(tenantId,
                properties.getAutoDegradeQualityFailures(), "人工纠错阈值触发：" + safeCode(failureCode), now);
            cache.remove(tenantId);
            if (changed == 1) {
                NailReceptionTenantMode mode = modeMapper.selectMode(tenantId);
                recordTransition(tenantId, ReceptionHashes.stableRequestId("quality-rules", tenantId,
                        String.valueOf(mode.getQualityWindowStart().getTime())),
                    ReceptionHashes.sha256("AUTO_QUALITY_RULES_ONLY", tenantId,
                        String.valueOf(mode.getQualityWindowStart().getTime())), NORMAL, RULES_ONLY,
                    mode.getReason(), true, null);
                metrics.event("tenant_quality_auto_degraded", tenantId);
            }
        } catch (DuplicateKeyException raced) {
            cache.remove(tenantId);
        } catch (RuntimeException persistenceFailure) {
            metrics.event("tenant_quality_record_failed", tenantId);
            log.warn("Reception quality failure could not update tenant mode, tenantId={}, type={}", tenantId,
                persistenceFailure.getClass().getSimpleName());
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public ReceptionTenantModeVo forceRulesOnly(String requestId, String reason, Long escalationAssigneeId) {
        return change(requestId, reason, RULES_ONLY, escalationAssigneeId);
    }

    @Transactional(rollbackFor = Exception.class)
    public ReceptionTenantModeVo resumeModel(String requestId, String reason, Long escalationAssigneeId) {
        return change(requestId, reason, NORMAL, escalationAssigneeId);
    }

    private ReceptionTenantModeVo change(String requestId, String reason, String targetMode,
                                         Long escalationAssigneeId) {
        String tenantId = featureGuard.requireFeature(NailConstants.FEATURE_RECEPTION);
        String validRequestId = NailRequestIds.requireValid(requestId);
        String normalizedReason = reason.trim();
        String requestHash = ReceptionHashes.sha256("TENANT_MODE", targetMode, normalizedReason);
        NailReceptionTenantModeTransition replay = transitionMapper.selectOne(
            Wrappers.<NailReceptionTenantModeTransition>lambdaQuery()
                .eq(NailReceptionTenantModeTransition::getTenantId, tenantId)
                .eq(NailReceptionTenantModeTransition::getRequestId, validRequestId).last("limit 1"), false);
        if (replay != null) {
            if (!requestHash.equals(replay.getRequestHash()) || !targetMode.equals(replay.getToMode())) {
                throw new NailBusinessException(NailErrorCode.RECEPTION_REQUEST_CONFLICT);
            }
            return toVo(modeOrDefault(tenantId));
        }
        NailReceptionTenantMode before = modeOrDefault(tenantId);
        if (!targetMode.equals(before.getMode())) {
            modeMapper.setManualMode(IdUtil.getSnowflakeNextId(), tenantId, targetMode, normalizedReason,
                new Date());
        }
        recordTransition(tenantId, validRequestId, requestHash, before.getMode(), targetMode,
            normalizedReason, false, operatorProvider.currentUserId());
        if (escalationAssigneeId != null) {
            applyEscalationAssignee(tenantId, escalationAssigneeId == 0 ? null : escalationAssigneeId);
        }
        cache.remove(tenantId);
        assigneeCache.remove(tenantId);
        metrics.event(RULES_ONLY.equals(targetMode) ? "tenant_manually_degraded" : "tenant_model_resumed",
            tenantId);
        return toVo(modeOrDefault(tenantId));
    }

    /** 写入租户级升级对象；行不存在时先按当前模式补建（0 行更新的兜底）。 */
    private void applyEscalationAssignee(String tenantId, Long assigneeId) {
        Date now = new Date();
        if (modeMapper.updateEscalationAssignee(tenantId, assigneeId, now) == 0) {
            NailReceptionTenantMode before = modeOrDefault(tenantId);
            modeMapper.setManualMode(IdUtil.getSnowflakeNextId(), tenantId, before.getMode(),
                before.getReason() == null ? "" : before.getReason(), now);
            modeMapper.updateEscalationAssignee(tenantId, assigneeId, now);
        }
    }

    private void recordTransition(String tenantId, String requestId, String requestHash, String fromMode,
                                  String toMode, String reason, boolean automatic, Long operatorId) {
        NailReceptionTenantModeTransition transition = new NailReceptionTenantModeTransition();
        transition.setTenantId(tenantId);
        transition.setRequestId(requestId);
        transition.setRequestHash(requestHash);
        transition.setFromMode(fromMode);
        transition.setToMode(toMode);
        transition.setReason(reason);
        transition.setAutomatic(automatic);
        transition.setOperatorId(operatorId);
        transitionMapper.insert(transition);
    }

    private NailReceptionTenantMode modeOrDefault(String tenantId) {
        NailReceptionTenantMode mode = modeMapper.selectMode(tenantId);
        if (mode != null) {
            return mode;
        }
        NailReceptionTenantMode normal = new NailReceptionTenantMode();
        normal.setTenantId(tenantId);
        normal.setMode(NORMAL);
        normal.setReason("");
        normal.setAutomatic(false);
        normal.setConsecutiveModelFailures(0);
        normal.setConsecutiveQualityFailures(0);
        normal.setVersion(0);
        return normal;
    }

    private static ReceptionTenantModeVo toVo(NailReceptionTenantMode mode) {
        return ReceptionTenantModeVo.builder().mode(mode.getMode()).reason(mode.getReason())
            .automatic(mode.getAutomatic()).consecutiveModelFailures(mode.getConsecutiveModelFailures())
            .failureWindowStart(mode.getFailureWindowStart()).triggeredTime(mode.getTriggeredTime())
            .consecutiveQualityFailures(mode.getConsecutiveQualityFailures())
            .qualityWindowStart(mode.getQualityWindowStart())
            .escalationAssigneeId(mode.getEscalationAssigneeId())
            .recoveredTime(mode.getRecoveredTime()).version(mode.getVersion()).updateTime(mode.getUpdateTime())
            .build();
    }

    private static String safeCode(String value) {
        return value == null || !value.matches("[A-Z0-9_:-]{1,64}") ? "MODEL_FAILURE" : value;
    }

    private record CachedMode(String mode, long expiresAtNanos) {
    }

    private record CachedAssignee(Long assigneeId, long expiresAtNanos) {
    }
}
