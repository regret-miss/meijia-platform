package org.ruoyi.nail.reception.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.common.core.utils.StringUtils;
import org.ruoyi.nail.booking.domain.NailScheduleSlot;
import org.ruoyi.nail.booking.mapper.NailScheduleSlotMapper;
import org.ruoyi.nail.booking.service.AppointmentService;
import org.ruoyi.nail.catalog.domain.NailService;
import org.ruoyi.nail.catalog.domain.NailServiceVariant;
import org.ruoyi.nail.catalog.mapper.NailServiceMapper;
import org.ruoyi.nail.catalog.mapper.NailServiceVariantMapper;
import org.ruoyi.nail.customer.domain.NailCustomerProfile;
import org.ruoyi.nail.customer.mapper.NailCustomerProfileMapper;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.domain.AppointmentDraftStatus;
import org.ruoyi.nail.reception.domain.NailAppointmentDraft;
import org.ruoyi.nail.reception.domain.NailAppointmentDraftTransition;
import org.ruoyi.nail.reception.domain.NailConversation;
import org.ruoyi.nail.reception.domain.NailConversationTransition;
import org.ruoyi.nail.reception.domain.NailHandoffTask;
import org.ruoyi.nail.reception.domain.ReceptionConversationStatus;
import org.ruoyi.nail.reception.dto.AbandonAppointmentDraftRequest;
import org.ruoyi.nail.reception.dto.AppointmentDraftVo;
import org.ruoyi.nail.reception.dto.ConfirmAppointmentDraftRequest;
import org.ruoyi.nail.reception.dto.UpdateAppointmentDraftRequest;
import org.ruoyi.nail.reception.lock.ReceptionConversationLockExecutor;
import org.ruoyi.nail.reception.mapper.NailAppointmentDraftMapper;
import org.ruoyi.nail.reception.mapper.NailAppointmentDraftTransitionMapper;
import org.ruoyi.nail.reception.mapper.NailConversationMapper;
import org.ruoyi.nail.reception.mapper.NailConversationTransitionMapper;
import org.ruoyi.nail.reception.mapper.NailHandoffTaskMapper;
import org.ruoyi.nail.reception.policy.ReceptionPolicyEngine;
import org.ruoyi.nail.reception.tool.ReceptionCapability;
import org.ruoyi.nail.reception.tool.ReceptionToolRegistry;
import org.ruoyi.nail.reception.tool.ReceptionToolRequest;
import org.ruoyi.nail.reception.tool.ReceptionToolResult;
import org.ruoyi.nail.shared.NailConstants;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.request.NailRequestIds;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Objects;

@Slf4j
@Service
@RequiredArgsConstructor
public class AppointmentDraftService {
    private static final List<String> MUTABLE_STATUSES = List.of(
        AppointmentDraftStatus.NEW, AppointmentDraftStatus.SERVICE_IDENTIFIED,
        AppointmentDraftStatus.SLOT_SELECTED, AppointmentDraftStatus.WAIT_CONFIRM);
    /** 自动预约关闭时确认动作的语义：草稿保留 + 转人工，而不是预约失败。 */
    private static final String MANUAL_CONFIRM_ACTION = "MANUAL_CONFIRM_REQUIRED";

    private final NailAppointmentDraftMapper draftMapper;
    private final NailAppointmentDraftTransitionMapper transitionMapper;
    private final NailConversationMapper conversationMapper;
    private final NailConversationTransitionMapper conversationTransitionMapper;
    private final NailHandoffTaskMapper handoffMapper;
    private final NailCustomerProfileMapper customerMapper;
    private final NailServiceVariantMapper variantMapper;
    private final NailServiceMapper serviceMapper;
    private final NailScheduleSlotMapper slotMapper;
    private final AppointmentService appointmentService;
    private final ReceptionToolRegistry toolRegistry;
    private final ReceptionPolicyEngine policyEngine;
    private final ReceptionConversationLockExecutor lockExecutor;
    private final ReceptionProperties properties;
    private final TenantFeatureGuard featureGuard;
    private final NailOperatorProvider operatorProvider;

    @Transactional(rollbackFor = Exception.class)
    public AppointmentDraftVo get(Long conversationId) {
        String tenantId = requireReception();
        requireConversation(tenantId, conversationId);
        NailAppointmentDraft draft = requireDraft(tenantId, conversationId);
        expireIfNecessary(draft, new Date());
        return toVo(requireDraft(tenantId, conversationId));
    }

    @Transactional(rollbackFor = Exception.class)
    public AppointmentDraftVo update(Long conversationId, String requestId, UpdateAppointmentDraftRequest request) {
        String tenantId = requireReception();
        String validRequestId = NailRequestIds.requireValid(requestId);
        String normalizedRemark = StringUtils.defaultString(request.remark()).trim();
        String requestHash = ReceptionHashes.sha256("UPDATE_DRAFT", String.valueOf(conversationId),
            String.valueOf(request.expectedVersion()), String.valueOf(request.customerId()),
            String.valueOf(request.serviceVariantId()), String.valueOf(request.technicianId()),
            String.valueOf(request.slotId()), normalizedRemark);
        return lockExecutor.execute(lockKey(tenantId, conversationId), () -> updateLocked(
            tenantId, conversationId, validRequestId, requestHash, request, normalizedRemark));
    }

    @Transactional(noRollbackFor = NailBusinessException.class)
    public AppointmentDraftVo confirm(Long conversationId, String requestId,
                                      ConfirmAppointmentDraftRequest request) {
        String tenantId = requireReception();
        String validRequestId = NailRequestIds.requireValid(requestId);
        String token = request.confirmationToken().trim();
        String requestHash = ReceptionHashes.sha256("CONFIRM_DRAFT", String.valueOf(conversationId), token);
        return lockExecutor.execute(lockKey(tenantId, conversationId),
            () -> confirmLocked(tenantId, conversationId, validRequestId, requestHash, token));
    }

    @Transactional(rollbackFor = Exception.class)
    public AppointmentDraftVo abandon(Long conversationId, String requestId,
                                      AbandonAppointmentDraftRequest request) {
        String tenantId = requireReception();
        String validRequestId = NailRequestIds.requireValid(requestId);
        String reason = request.reason().trim();
        String requestHash = ReceptionHashes.sha256("ABANDON_DRAFT", String.valueOf(conversationId),
            String.valueOf(request.expectedVersion()), reason);
        return lockExecutor.execute(lockKey(tenantId, conversationId),
            () -> abandonLocked(tenantId, conversationId, validRequestId, requestHash,
                request.expectedVersion(), reason));
    }

    @Transactional(rollbackFor = Exception.class)
    public int expireDue(Date now, int limit) {
        int expired = 0;
        for (NailAppointmentDraft draft : draftMapper.selectExpired(now, limit)) {
            if (draftMapper.expire(draft.getTenantId(), draft.getId(), draft.getVersion(),
                "预约草稿已过期", now) == 1) {
                recordTransition(draft.getTenantId(), draft, ReceptionHashes.stableRequestId("draft-expire",
                        draft.getTenantId(), String.valueOf(draft.getId()), String.valueOf(draft.getVersion())),
                    ReceptionHashes.sha256("EXPIRE_DRAFT", String.valueOf(draft.getId()),
                        String.valueOf(draft.getVersion())), "EXPIRE", draft.getStatus(),
                    AppointmentDraftStatus.ABANDONED, draft.getVersion() + 1, "", "预约草稿已过期", null);
                expired++;
            }
        }
        return expired;
    }

    private AppointmentDraftVo updateLocked(String tenantId, Long conversationId, String requestId,
                                             String requestHash, UpdateAppointmentDraftRequest request,
                                             String remark) {
        requireConversation(tenantId, conversationId);
        NailAppointmentDraftTransition replay = findTransition(tenantId, requestId);
        if (replay != null) {
            validateReplay(replay, null, requestHash, "UPDATE", "RESTART", "UPDATE_NOOP");
            return toVo(requireDraft(tenantId, conversationId));
        }

        DraftEvidence evidence = validateAndLoadEvidence(tenantId, request);
        String nextStatus = deriveStatus(request);
        NailAppointmentDraft current = findDraft(tenantId, conversationId);
        if (current == null) {
            if (request.expectedVersion() != 0) {
                throw conflict();
            }
            NailAppointmentDraft created = new NailAppointmentDraft();
            created.setTenantId(tenantId);
            created.setConversationId(conversationId);
            applySnapshot(created, request, remark);
            created.setStatus(nextStatus);
            created.setVersion(1);
            created.setExpiresTime(expiryFrom(new Date()));
            created.setAppointmentId(null);
            created.setAbandonReason("");
            created.setConfirmationHash(confirmationHash(tenantId, created, evidence));
            try {
                draftMapper.insert(created);
            } catch (DuplicateKeyException raced) {
                throw conflict();
            }
            recordTransition(tenantId, created, requestId, requestHash, "UPDATE", "", nextStatus,
                created.getVersion(), created.getConfirmationHash(), "", operatorProvider.currentUserId());
            return toVo(created, evidence);
        }

        expireIfNecessary(current, new Date());
        current = requireDraft(tenantId, conversationId);
        if (!Objects.equals(current.getVersion(), request.expectedVersion())) {
            throw conflict();
        }
        int nextVersion = current.getVersion() + 1;
        NailAppointmentDraft proposed = copyForSnapshot(current, request, remark, nextStatus, nextVersion);
        String nextConfirmationHash = confirmationHash(tenantId, proposed, evidence);
        boolean restart = AppointmentDraftStatus.BOOKED.equals(current.getStatus())
            || AppointmentDraftStatus.ABANDONED.equals(current.getStatus());
        if (!restart && sameSnapshot(current, proposed)
            && Objects.equals(current.getConfirmationHash(), nextConfirmationHash)) {
            recordTransition(tenantId, current, requestId, requestHash, "UPDATE_NOOP", current.getStatus(),
                current.getStatus(), current.getVersion(), current.getConfirmationHash(), "",
                operatorProvider.currentUserId());
            return toVo(current, evidence);
        }

        int changed = draftMapper.update(null, Wrappers.<NailAppointmentDraft>lambdaUpdate()
            .eq(NailAppointmentDraft::getTenantId, tenantId).eq(NailAppointmentDraft::getId, current.getId())
            .eq(NailAppointmentDraft::getVersion, current.getVersion())
            .set(NailAppointmentDraft::getCustomerId, request.customerId())
            .set(NailAppointmentDraft::getServiceVariantId, request.serviceVariantId())
            .set(NailAppointmentDraft::getTechnicianId, request.technicianId())
            .set(NailAppointmentDraft::getSlotId, request.slotId())
            .set(NailAppointmentDraft::getRemark, remark)
            .set(NailAppointmentDraft::getStatus, nextStatus)
            .set(NailAppointmentDraft::getVersion, nextVersion)
            .set(NailAppointmentDraft::getConfirmationHash, nextConfirmationHash)
            .set(NailAppointmentDraft::getExpiresTime, proposed.getExpiresTime())
            .set(NailAppointmentDraft::getAppointmentId, null)
            .set(NailAppointmentDraft::getAbandonReason, "")
            .set(NailAppointmentDraft::getUpdateTime, new Date()));
        if (changed != 1) {
            throw conflict();
        }
        String action = restart ? "RESTART" : "UPDATE";
        recordTransition(tenantId, current, requestId, requestHash, action, current.getStatus(), nextStatus,
            nextVersion, nextConfirmationHash, "", operatorProvider.currentUserId());
        return toVo(requireDraft(tenantId, conversationId));
    }

    private AppointmentDraftVo confirmLocked(String tenantId, Long conversationId, String requestId,
                                              String requestHash, String token) {
        requireConversation(tenantId, conversationId);
        NailAppointmentDraft draft = requireDraft(tenantId, conversationId);
        NailAppointmentDraftTransition replay = findTransition(tenantId, requestId);
        if (replay != null) {
            validateReplay(replay, draft.getId(), requestHash, "CONFIRM", "BOOKING_FAILED", MANUAL_CONFIRM_ACTION);
            if ("BOOKING_FAILED".equals(replay.getAction())) {
                throw new NailBusinessException(NailErrorCode.RECEPTION_APPOINTMENT_FAILED);
            }
            return toVo(draft);
        }
        if (AppointmentDraftStatus.BOOKED.equals(draft.getStatus())) {
            requireToken(draft.getConfirmationHash(), token);
            recordTransition(tenantId, draft, requestId, requestHash, "CONFIRM", AppointmentDraftStatus.BOOKED,
                AppointmentDraftStatus.BOOKED, draft.getVersion(), draft.getConfirmationHash(),
                "重复确认返回原预约", operatorProvider.currentUserId());
            return toVo(draft);
        }
        expireIfNecessary(draft, new Date());
        draft = requireDraft(tenantId, conversationId);
        if (!AppointmentDraftStatus.WAIT_CONFIRM.equals(draft.getStatus()) || !complete(draft)) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_APPOINTMENT_DRAFT_INVALID,
                "预约草稿尚未具备确认条件");
        }
        DraftEvidence evidence = loadEvidence(tenantId, draft.getCustomerId(), draft.getServiceVariantId(),
            draft.getTechnicianId(), draft.getSlotId());
        String currentHash = confirmationHash(tenantId, draft, evidence);
        requireToken(draft.getConfirmationHash(), token);
        requireToken(currentHash, token);
        policyEngine.requireCapability(ReceptionCapability.CREATE_APPOINTMENT, tenantId);

        String toolRequestId = ReceptionHashes.stableRequestId("draft-book", tenantId,
            String.valueOf(draft.getId()), token);
        ReceptionToolResult result;
        try {
            result = toolRegistry.execute(ReceptionCapability.CREATE_APPOINTMENT,
                ReceptionToolRequest.appointment(tenantId, draft.getCustomerId(), draft.getServiceVariantId(),
                    draft.getTechnicianId(), draft.getSlotId(), draft.getRemark(), toolRequestId));
            if (result.manualConfirmationRequired()) {
                // 开关关闭时工具零写入并回报"需人工确认"：这是明确的转人工语义，不是预约故障，
                // 草稿保持 WAIT_CONFIRM 交给店员，绝不能落 BOOKING_FAILED
                return requireManualConfirmation(tenantId, conversationId, draft, evidence, requestId, requestHash);
            }
            if (result.resourceId() == null) {
                throw new IllegalStateException("Appointment tool returned no resource id");
            }
            // 预约状态迁移只能在此处（人工确认后的领域流程）执行：工具只创建待确认预约，
            // 永不自行确认，避免开关翻转后 AI 直接写业务状态。
            // 确认必须走独立事务：预约是工具在池线程 REQUIRES_NEW 里提交的，外层事务的读视图
            // 看不到它；且确认失败时不能毒化外层，BOOKING_FAILED 转人工路径才能落库
            appointmentService.confirmInNewTransaction(result.resourceId(), toolRequestId + "-confirm");
        } catch (RuntimeException bookingFailure) {
            log.warn("预约草稿确认 booking 失败 conversation={} draft={} request={}", conversationId,
                draft.getId(), requestId, bookingFailure);
            recordTransition(tenantId, draft, requestId, requestHash, "BOOKING_FAILED", draft.getStatus(),
                draft.getStatus(), draft.getVersion(), draft.getConfirmationHash(), safeFailure(bookingFailure),
                operatorProvider.currentUserId());
            openHandoff(tenantId, requireConversation(tenantId, conversationId), draft, "APPOINTMENT_FAILURE",
                "自动预约失败，请人工核对草稿和可用时段", "DRAFT_BOOKING_FAILURE", "BOOKING_FAILURE_HANDOFF",
                "draft-handoff", "[\"createAppointment\"]", safeFailure(bookingFailure));
            throw new NailBusinessException(NailErrorCode.RECEPTION_APPOINTMENT_FAILED);
        }

        int nextVersion = draft.getVersion() + 1;
        int changed = draftMapper.update(null, Wrappers.<NailAppointmentDraft>lambdaUpdate()
            .eq(NailAppointmentDraft::getTenantId, tenantId).eq(NailAppointmentDraft::getId, draft.getId())
            .eq(NailAppointmentDraft::getVersion, draft.getVersion())
            .eq(NailAppointmentDraft::getStatus, AppointmentDraftStatus.WAIT_CONFIRM)
            .eq(NailAppointmentDraft::getConfirmationHash, token)
            .set(NailAppointmentDraft::getStatus, AppointmentDraftStatus.BOOKED)
            .set(NailAppointmentDraft::getVersion, nextVersion)
            .set(NailAppointmentDraft::getAppointmentId, result.resourceId())
            .set(NailAppointmentDraft::getUpdateTime, new Date()));
        if (changed != 1) {
            throw conflict();
        }
        recordTransition(tenantId, draft, requestId, requestHash, "CONFIRM", draft.getStatus(),
            AppointmentDraftStatus.BOOKED, nextVersion, token, "", operatorProvider.currentUserId());
        return toVo(requireDraft(tenantId, conversationId));
    }

    /**
     * 自动预约关闭时的确认结果：草稿保持 WAIT_CONFIRM（零业务写入，预约状态不动），
     * 只留一条 MANUAL_CONFIRM_REQUIRED 审计并开一条人工处理任务——"需人工确认"必须可被店员看到，
     * 且不能被记成 BOOKING_FAILED 让调用方以为系统故障。
     */
    private AppointmentDraftVo requireManualConfirmation(String tenantId, Long conversationId,
                                                         NailAppointmentDraft draft, DraftEvidence evidence,
                                                         String requestId, String requestHash) {
        NailConversation conversation = requireConversation(tenantId, conversationId);
        openHandoff(tenantId, conversation, draft, MANUAL_CONFIRM_ACTION,
            "自动预约未开启，预约草稿需店员人工确认", "DRAFT_MANUAL_CONFIRM", "MANUAL_CONFIRM_HANDOFF",
            "draft-manual-confirm", "[\"confirmAppointmentDraft\"]", "AUTO_APPOINTMENT_DISABLED");
        recordTransition(tenantId, draft, requestId, requestHash, MANUAL_CONFIRM_ACTION, draft.getStatus(),
            draft.getStatus(), draft.getVersion(), draft.getConfirmationHash(), "自动预约未开启，转人工确认",
            operatorProvider.currentUserId());
        return toVo(draft, evidence);
    }

    private AppointmentDraftVo abandonLocked(String tenantId, Long conversationId, String requestId,
                                              String requestHash, Integer expectedVersion, String reason) {
        requireConversation(tenantId, conversationId);
        NailAppointmentDraftTransition replay = findTransition(tenantId, requestId);
        if (replay != null) {
            validateReplay(replay, null, requestHash, "ABANDON");
            return toVo(requireDraft(tenantId, conversationId));
        }
        NailAppointmentDraft draft = requireDraft(tenantId, conversationId);
        if (AppointmentDraftStatus.ABANDONED.equals(draft.getStatus())) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_APPOINTMENT_DRAFT_CONFLICT);
        }
        if (AppointmentDraftStatus.BOOKED.equals(draft.getStatus())
            || !Objects.equals(draft.getVersion(), expectedVersion)) {
            throw conflict();
        }
        int nextVersion = draft.getVersion() + 1;
        int changed = draftMapper.update(null, Wrappers.<NailAppointmentDraft>lambdaUpdate()
            .eq(NailAppointmentDraft::getTenantId, tenantId).eq(NailAppointmentDraft::getId, draft.getId())
            .eq(NailAppointmentDraft::getVersion, draft.getVersion()).in(NailAppointmentDraft::getStatus,
                MUTABLE_STATUSES)
            .set(NailAppointmentDraft::getStatus, AppointmentDraftStatus.ABANDONED)
            .set(NailAppointmentDraft::getVersion, nextVersion)
            .set(NailAppointmentDraft::getConfirmationHash, "")
            .set(NailAppointmentDraft::getAbandonReason, reason)
            .set(NailAppointmentDraft::getUpdateTime, new Date()));
        if (changed != 1) {
            throw conflict();
        }
        recordTransition(tenantId, draft, requestId, requestHash, "ABANDON", draft.getStatus(),
            AppointmentDraftStatus.ABANDONED, nextVersion, "", reason, operatorProvider.currentUserId());
        return toVo(requireDraft(tenantId, conversationId));
    }

    private DraftEvidence validateAndLoadEvidence(String tenantId, UpdateAppointmentDraftRequest request) {
        if (request.serviceVariantId() == null
            && (request.slotId() != null || request.technicianId() != null)) {
            throw invalid("选择技师或时段前必须先选择服务");
        }
        if ((request.slotId() == null) != (request.technicianId() == null)) {
            throw invalid("技师与预约时段必须同时选择");
        }
        return loadEvidence(tenantId, request.customerId(), request.serviceVariantId(),
            request.technicianId(), request.slotId());
    }

    private DraftEvidence loadEvidence(String tenantId, Long customerId, Long variantId,
                                       Long technicianId, Long slotId) {
        NailCustomerProfile customer = null;
        if (customerId != null) {
            customer = customerMapper.selectOne(Wrappers.<NailCustomerProfile>lambdaQuery()
                .eq(NailCustomerProfile::getTenantId, tenantId).eq(NailCustomerProfile::getId, customerId)
                .eq(NailCustomerProfile::getStatus, "ACTIVE").last("limit 1"), false);
            if (customer == null) {
                throw invalid("客户不存在或不可用");
            }
        }
        NailServiceVariant variant = null;
        NailService service = null;
        if (variantId != null) {
            variant = variantMapper.selectOne(Wrappers.<NailServiceVariant>lambdaQuery()
                .eq(NailServiceVariant::getTenantId, tenantId).eq(NailServiceVariant::getId, variantId)
                .eq(NailServiceVariant::getStatus, "0").last("limit 1"), false);
            if (variant == null) {
                throw invalid("服务价目不存在或已停用");
            }
            service = serviceMapper.selectOne(Wrappers.<NailService>lambdaQuery()
                .eq(NailService::getTenantId, tenantId).eq(NailService::getId, variant.getServiceId())
                .eq(NailService::getStatus, "0").last("limit 1"), false);
            if (service == null) {
                throw invalid("服务不存在或已停用");
            }
        }
        NailScheduleSlot slot = null;
        if (slotId != null) {
            slot = slotMapper.selectOne(Wrappers.<NailScheduleSlot>lambdaQuery()
                .eq(NailScheduleSlot::getTenantId, tenantId).eq(NailScheduleSlot::getId, slotId)
                .eq(NailScheduleSlot::getStatus, "OPEN").last("limit 1"), false);
            if (slot == null || slot.getStartTime() == null || !slot.getStartTime().after(new Date())) {
                throw invalid("预约时段不存在、已关闭或已过期");
            }
            if (!Objects.equals(slot.getTechnicianId(), technicianId)) {
                throw invalid("预约技师与时段不一致");
            }
        }
        return new DraftEvidence(customer, service, variant, slot);
    }

    private String confirmationHash(String tenantId, NailAppointmentDraft draft, DraftEvidence evidence) {
        if (!AppointmentDraftStatus.WAIT_CONFIRM.equals(draft.getStatus()) || !complete(draft)) {
            return "";
        }
        return ReceptionHashes.sha256("APPOINTMENT_CONFIRMATION_V1", tenantId,
            String.valueOf(draft.getConversationId()), String.valueOf(draft.getCustomerId()),
            String.valueOf(draft.getServiceVariantId()), evidence.service() == null ? "" : evidence.service().getName(),
            evidence.variant() == null ? "" : evidence.variant().getName(),
            evidence.variant() == null ? "" : String.valueOf(evidence.variant().getPriceCent()),
            String.valueOf(draft.getTechnicianId()), String.valueOf(draft.getSlotId()),
            evidence.slot() == null ? "" : String.valueOf(evidence.slot().getStartTime().getTime()),
            evidence.slot() == null ? "" : String.valueOf(evidence.slot().getEndTime().getTime()),
            StringUtils.defaultString(draft.getRemark()), String.valueOf(draft.getVersion()));
    }

    /**
     * 打开（或复用）一条人工处理任务，并在会话仍为 AI_ACTIVE 时把会话切到 HANDOFF。
     * 触发类型/原因由调用方给定（预约失败、自动预约关闭需人工确认等），
     * 失败码只进摘要与幂等哈希，不落客户原文。
     */
    private void openHandoff(String tenantId, NailConversation conversation, NailAppointmentDraft draft,
                             String triggerType, String reason, String requestHashDomain,
                             String transitionAction, String requestIdDomain, String toolsJson,
                             String failureCode) {
        NailHandoffTask active = handoffMapper.selectOne(Wrappers.<NailHandoffTask>lambdaQuery()
            .eq(NailHandoffTask::getTenantId, tenantId).eq(NailHandoffTask::getConversationId, conversation.getId())
            .in(NailHandoffTask::getStatus, "OPEN", "ASSIGNED").orderByDesc(NailHandoffTask::getCreateTime)
            .last("limit 1"), false);
        Date now = new Date();
        Long taskId;
        if (active == null) {
            NailHandoffTask task = new NailHandoffTask();
            task.setTenantId(tenantId);
            task.setConversationId(conversation.getId());
            task.setCustomerId(draft.getCustomerId());
            task.setSourceMessageId(null);
            task.setRequestId(ReceptionHashes.stableRequestId(requestIdDomain, tenantId,
                String.valueOf(draft.getId()), String.valueOf(draft.getVersion())));
            task.setRequestHash(ReceptionHashes.sha256(requestHashDomain, String.valueOf(draft.getId()),
                String.valueOf(draft.getVersion()), failureCode));
            task.setTriggerType(triggerType);
            task.setReason(reason);
            task.setSummaryJson("{\"draftId\":\"" + draft.getId() + "\",\"failureCode\":\"" + failureCode + "\"}");
            task.setRecentMessagesJson("[]");
            task.setToolsJson(toolsJson);
            task.setStatus("OPEN");
            task.setFirstResponseDeadline(Date.from(now.toInstant().plus(properties.getHandoffFirstResponseSla())));
            task.setEscalationLevel(0);
            task.setResolutionNote("");
            task.setCloseReason("");
            handoffMapper.insert(task);
            taskId = task.getId();
        } else {
            taskId = active.getId();
        }
        if (ReceptionConversationStatus.AI_ACTIVE.equals(conversation.getStatus())) {
            int changed = conversationMapper.update(null, Wrappers.<NailConversation>lambdaUpdate()
                .eq(NailConversation::getTenantId, tenantId).eq(NailConversation::getId, conversation.getId())
                .eq(NailConversation::getStatus, ReceptionConversationStatus.AI_ACTIVE)
                .set(NailConversation::getStatus, ReceptionConversationStatus.HANDOFF)
                .set(NailConversation::getHandoffTaskId, taskId).set(NailConversation::getUpdateTime, now));
            if (changed == 1) {
                NailConversationTransition transition = new NailConversationTransition();
                transition.setTenantId(tenantId);
                transition.setConversationId(conversation.getId());
                transition.setHandoffTaskId(taskId);
                transition.setRequestId(ReceptionHashes.stableRequestId(requestIdDomain + "-state", tenantId,
                    String.valueOf(draft.getId()), String.valueOf(draft.getVersion())));
                transition.setRequestHash(ReceptionHashes.sha256(requestHashDomain + "_HANDOFF",
                    String.valueOf(conversation.getId()), String.valueOf(taskId)));
                transition.setAction(transitionAction);
                transition.setFromStatus(ReceptionConversationStatus.AI_ACTIVE);
                transition.setToStatus(ReceptionConversationStatus.HANDOFF);
                transition.setOperatorId(operatorProvider.currentUserId());
                transition.setReason(reason);
                conversationTransitionMapper.insert(transition);
            }
        }
    }

    private void expireIfNecessary(NailAppointmentDraft draft, Date now) {
        if (!MUTABLE_STATUSES.contains(draft.getStatus()) || draft.getExpiresTime() == null
            || draft.getExpiresTime().after(now)) {
            return;
        }
        if (draftMapper.expire(draft.getTenantId(), draft.getId(), draft.getVersion(),
            "预约草稿已过期", now) == 1) {
            recordTransition(draft.getTenantId(), draft, ReceptionHashes.stableRequestId("draft-expire",
                    draft.getTenantId(), String.valueOf(draft.getId()), String.valueOf(draft.getVersion())),
                ReceptionHashes.sha256("EXPIRE_DRAFT", String.valueOf(draft.getId()),
                    String.valueOf(draft.getVersion())), "EXPIRE", draft.getStatus(),
                AppointmentDraftStatus.ABANDONED, draft.getVersion() + 1, "", "预约草稿已过期", null);
        }
    }

    private void recordTransition(String tenantId, NailAppointmentDraft draft, String requestId,
                                  String requestHash, String action, String fromStatus, String toStatus,
                                  Integer version, String confirmationHash, String reason, Long operatorId) {
        NailAppointmentDraftTransition transition = new NailAppointmentDraftTransition();
        transition.setTenantId(tenantId);
        transition.setDraftId(draft.getId());
        transition.setRequestId(requestId);
        transition.setRequestHash(requestHash);
        transition.setAction(action);
        transition.setFromStatus(fromStatus);
        transition.setToStatus(toStatus);
        transition.setDraftVersion(version);
        transition.setConfirmationHash(StringUtils.defaultString(confirmationHash));
        transition.setOperatorId(operatorId);
        transition.setReason(StringUtils.defaultString(reason));
        transitionMapper.insert(transition);
    }

    private AppointmentDraftVo toVo(NailAppointmentDraft draft) {
        DraftEvidence evidence;
        try {
            evidence = loadEvidence(draft.getTenantId(), draft.getCustomerId(), draft.getServiceVariantId(),
                draft.getTechnicianId(), draft.getSlotId());
        } catch (NailBusinessException staleReference) {
            evidence = new DraftEvidence(null, null, null, null);
        }
        return toVo(draft, evidence);
    }

    private AppointmentDraftVo toVo(NailAppointmentDraft draft, DraftEvidence evidence) {
        String token = null;
        if (AppointmentDraftStatus.WAIT_CONFIRM.equals(draft.getStatus())) {
            String currentHash = confirmationHash(draft.getTenantId(), draft, evidence);
            if (secureEquals(currentHash, draft.getConfirmationHash())) {
                token = draft.getConfirmationHash();
            }
        }
        return AppointmentDraftVo.builder().id(draft.getId()).conversationId(draft.getConversationId())
            .customerId(draft.getCustomerId()).serviceVariantId(draft.getServiceVariantId())
            .technicianId(draft.getTechnicianId()).slotId(draft.getSlotId())
            .serviceName(evidence.service() == null ? "" : evidence.service().getName())
            .variantName(evidence.variant() == null ? "" : evidence.variant().getName())
            .priceCent(evidence.variant() == null ? null : evidence.variant().getPriceCent())
            .appointmentStartTime(evidence.slot() == null ? null : evidence.slot().getStartTime())
            .appointmentEndTime(evidence.slot() == null ? null : evidence.slot().getEndTime())
            .remark(draft.getRemark()).status(draft.getStatus()).version(draft.getVersion())
            .confirmationToken(token).expiresTime(draft.getExpiresTime()).appointmentId(draft.getAppointmentId())
            .abandonReason(draft.getAbandonReason()).createTime(draft.getCreateTime())
            .updateTime(draft.getUpdateTime()).build();
    }

    private NailAppointmentDraft findDraft(String tenantId, Long conversationId) {
        return draftMapper.selectOne(Wrappers.<NailAppointmentDraft>lambdaQuery()
            .eq(NailAppointmentDraft::getTenantId, tenantId)
            .eq(NailAppointmentDraft::getConversationId, conversationId).last("limit 1"), false);
    }

    private NailAppointmentDraft requireDraft(String tenantId, Long conversationId) {
        NailAppointmentDraft draft = findDraft(tenantId, conversationId);
        if (draft == null) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_APPOINTMENT_DRAFT_NOT_FOUND);
        }
        return draft;
    }

    private NailConversation requireConversation(String tenantId, Long conversationId) {
        NailConversation conversation = conversationMapper.selectOne(Wrappers.<NailConversation>lambdaQuery()
            .eq(NailConversation::getTenantId, tenantId).eq(NailConversation::getId, conversationId)
            .last("limit 1"), false);
        if (conversation == null) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_CONVERSATION_NOT_FOUND);
        }
        return conversation;
    }

    private NailAppointmentDraftTransition findTransition(String tenantId, String requestId) {
        return transitionMapper.selectOne(Wrappers.<NailAppointmentDraftTransition>lambdaQuery()
            .eq(NailAppointmentDraftTransition::getTenantId, tenantId)
            .eq(NailAppointmentDraftTransition::getRequestId, requestId).last("limit 1"), false);
    }

    private static void validateReplay(NailAppointmentDraftTransition replay, Long draftId,
                                       String requestHash, String... allowedActions) {
        boolean allowed = List.of(allowedActions).contains(replay.getAction());
        if ((draftId != null && !draftId.equals(replay.getDraftId())) || !allowed
            || !requestHash.equals(replay.getRequestHash())) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_REQUEST_CONFLICT);
        }
    }

    private static String deriveStatus(UpdateAppointmentDraftRequest request) {
        if (request.serviceVariantId() == null) {
            return AppointmentDraftStatus.NEW;
        }
        if (request.slotId() == null) {
            return AppointmentDraftStatus.SERVICE_IDENTIFIED;
        }
        if (request.customerId() == null) {
            return AppointmentDraftStatus.SLOT_SELECTED;
        }
        return AppointmentDraftStatus.WAIT_CONFIRM;
    }

    private static void applySnapshot(NailAppointmentDraft draft, UpdateAppointmentDraftRequest request,
                                      String remark) {
        draft.setCustomerId(request.customerId());
        draft.setServiceVariantId(request.serviceVariantId());
        draft.setTechnicianId(request.technicianId());
        draft.setSlotId(request.slotId());
        draft.setRemark(remark);
    }

    private NailAppointmentDraft copyForSnapshot(NailAppointmentDraft current,
                                                 UpdateAppointmentDraftRequest request, String remark,
                                                 String status, int version) {
        NailAppointmentDraft proposed = new NailAppointmentDraft();
        proposed.setId(current.getId());
        proposed.setTenantId(current.getTenantId());
        proposed.setConversationId(current.getConversationId());
        applySnapshot(proposed, request, remark);
        proposed.setStatus(status);
        proposed.setVersion(version);
        proposed.setExpiresTime(expiryFrom(new Date()));
        return proposed;
    }

    private static boolean sameSnapshot(NailAppointmentDraft left, NailAppointmentDraft right) {
        return Objects.equals(left.getCustomerId(), right.getCustomerId())
            && Objects.equals(left.getServiceVariantId(), right.getServiceVariantId())
            && Objects.equals(left.getTechnicianId(), right.getTechnicianId())
            && Objects.equals(left.getSlotId(), right.getSlotId())
            && Objects.equals(StringUtils.defaultString(left.getRemark()), StringUtils.defaultString(right.getRemark()))
            && Objects.equals(left.getStatus(), right.getStatus());
    }

    private Date expiryFrom(Date now) {
        Instant expiry = now.toInstant().plus(properties.getAppointmentDraftTtl());
        return Date.from(expiry);
    }

    private static boolean complete(NailAppointmentDraft draft) {
        return draft.getCustomerId() != null && draft.getServiceVariantId() != null
            && draft.getTechnicianId() != null && draft.getSlotId() != null;
    }

    private static void requireToken(String expected, String supplied) {
        if (!secureEquals(expected, supplied)) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_APPOINTMENT_CONFIRMATION_INVALID);
        }
    }

    private static boolean secureEquals(String left, String right) {
        return left != null && right != null && MessageDigest.isEqual(
            left.getBytes(StandardCharsets.UTF_8), right.getBytes(StandardCharsets.UTF_8));
    }

    private static String safeFailure(RuntimeException failure) {
        if (failure instanceof NailBusinessException business) {
            return business.getErrorCode().getCode();
        }
        return "APPOINTMENT_TOOL_FAILURE";
    }

    private String requireReception() {
        return featureGuard.requireFeature(NailConstants.FEATURE_RECEPTION);
    }

    private static String lockKey(String tenantId, Long conversationId) {
        return "nail:reception:draft:" + tenantId + ":" + conversationId;
    }

    private static NailBusinessException invalid(String message) {
        return new NailBusinessException(NailErrorCode.RECEPTION_APPOINTMENT_DRAFT_INVALID, message);
    }

    private static NailBusinessException conflict() {
        return new NailBusinessException(NailErrorCode.RECEPTION_APPOINTMENT_DRAFT_CONFLICT);
    }

    private record DraftEvidence(NailCustomerProfile customer, NailService service,
                                 NailServiceVariant variant, NailScheduleSlot slot) {
    }
}
