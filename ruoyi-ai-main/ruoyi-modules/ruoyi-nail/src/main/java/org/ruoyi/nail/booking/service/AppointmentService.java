package org.ruoyi.nail.booking.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.utils.StringUtils;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.booking.config.BookingProperties;
import org.ruoyi.nail.booking.domain.NailAppointment;
import org.ruoyi.nail.booking.domain.NailAppointmentTransition;
import org.ruoyi.nail.booking.domain.NailCheckin;
import org.ruoyi.nail.booking.domain.NailConsumeLog;
import org.ruoyi.nail.booking.domain.NailScheduleSlot;
import org.ruoyi.nail.booking.dto.AppointmentQuery;
import org.ruoyi.nail.booking.dto.AppointmentVo;
import org.ruoyi.nail.booking.dto.CancelAppointmentRequest;
import org.ruoyi.nail.booking.dto.CheckinAppointmentRequest;
import org.ruoyi.nail.booking.dto.CreateAppointmentRequest;
import org.ruoyi.nail.booking.dto.CreateWaitlistRequest;
import org.ruoyi.nail.booking.dto.WaitlistVo;
import org.ruoyi.nail.booking.lock.BookingLockExecutor;
import org.ruoyi.nail.booking.mapper.NailAppointmentMapper;
import org.ruoyi.nail.booking.mapper.NailAppointmentTransitionMapper;
import org.ruoyi.nail.booking.mapper.NailCheckinMapper;
import org.ruoyi.nail.booking.mapper.NailConsumeLogMapper;
import org.ruoyi.nail.booking.mapper.NailScheduleSlotMapper;
import org.ruoyi.nail.catalog.domain.NailServiceVariant;
import org.ruoyi.nail.catalog.mapper.NailServiceVariantMapper;
import org.ruoyi.nail.customer.domain.NailCustomerProfile;
import org.ruoyi.nail.customer.mapper.NailCustomerProfileMapper;
import org.ruoyi.nail.shared.NailConstants;
import org.ruoyi.nail.shared.NailPageQueries;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.request.NailRequestIds;
import org.ruoyi.nail.shared.security.NailOperatorContext;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;
import org.ruoyi.nail.touch.service.TouchTaskPlanner;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.List;

@Service
@RequiredArgsConstructor
@lombok.extern.slf4j.Slf4j
public class AppointmentService {

    /** 列表缺省页大小兜底：pageSize 缺省时回落 20 条（与前端分页默认一致），避免 PageQuery 默认的"查全部"。 */
    private static final int DEFAULT_PAGE_SIZE = 20;

    private final NailAppointmentMapper appointmentMapper;
    private final NailAppointmentTransitionMapper transitionMapper;
    private final NailScheduleSlotMapper slotMapper;
    private final NailCheckinMapper checkinMapper;
    private final NailConsumeLogMapper consumeLogMapper;
    private final NailCustomerProfileMapper customerMapper;
    private final NailServiceVariantMapper variantMapper;
    private final TenantFeatureGuard featureGuard;
    private final NailOperatorProvider operatorProvider;
    private final BookingLockExecutor lockExecutor;
    private final BookingProperties properties;
    private final ObjectMapper objectMapper;
    private final TouchTaskPlanner touchTaskPlanner;
    private final WaitlistService waitlistService;

    public TableDataInfo<AppointmentVo> list(AppointmentQuery query, PageQuery pageQuery) {
        String tenantId = requireBooking();
        validateQueryRange(query);
        Page<NailAppointment> page = appointmentMapper.selectPage(
            NailPageQueries.withDefaultSize(pageQuery, DEFAULT_PAGE_SIZE).build(),
            Wrappers.<NailAppointment>lambdaQuery()
                .eq(NailAppointment::getTenantId, tenantId)
                .eq(query.getCustomerId() != null, NailAppointment::getCustomerId, query.getCustomerId())
                .eq(query.getTechnicianId() != null, NailAppointment::getTechnicianId, query.getTechnicianId())
                .eq(StringUtils.isNotBlank(query.getStatus()), NailAppointment::getStatus, query.getStatus())
                .ge(query.getFrom() != null, NailAppointment::getAppointmentTime, query.getFrom())
                .lt(query.getTo() != null, NailAppointment::getAppointmentTime, query.getTo())
                .orderByDesc(NailAppointment::getAppointmentTime)
                .orderByDesc(NailAppointment::getId));
        return TableDataInfo.build(page.convert(this::toVo));
    }

    public AppointmentVo get(Long appointmentId) {
        return toVo(requireAppointment(requireBooking(), appointmentId));
    }

    @Transactional(rollbackFor = Exception.class)
    public AppointmentVo create(String requestId, CreateAppointmentRequest request) {
        String tenantId = requireBooking();
        String validRequestId = NailRequestIds.requireValid(requestId);
        String requestHash = BookingRequestHasher.appointment(request);
        NailAppointment existing = findAppointmentByRequest(tenantId, validRequestId);
        if (existing != null) {
            return idempotentAppointment(existing, requestHash);
        }
        String lockKey = slotLockKey(tenantId, request.getSlotId());
        return lockExecutor.execute(lockKey,
            () -> createLocked(tenantId, validRequestId, requestHash, request));
    }

    /**
     * 创建预约，满员时自动转入候补队列（不抛 BOOKING_SLOT_FULL）。
     * 供接待 AI 主动引导客户排候补使用。返回结果标识最终是"预约成功"还是"已排候补"。
     */
    @Transactional(rollbackFor = Exception.class)
    public AppointmentOutcome createWithWaitlistFallback(String requestId, CreateAppointmentRequest request) {
        String tenantId = requireBooking();
        String validRequestId = NailRequestIds.requireValid(requestId);
        String requestHash = BookingRequestHasher.appointment(request);
        NailAppointment existing = findAppointmentByRequest(tenantId, validRequestId);
        if (existing != null) {
            return new AppointmentOutcome(true, idempotentAppointment(existing, requestHash), null);
        }
        String lockKey = slotLockKey(tenantId, request.getSlotId());
        return lockExecutor.execute(lockKey, () -> createOrWaitlistLocked(tenantId, validRequestId,
            requestHash, request));
    }

    /**
     * 满员时自动进候补的创建路径。复用 {@link #createLocked} 的校验逻辑，仅在满员分支改为进候补。
     */
    private AppointmentOutcome createOrWaitlistLocked(String tenantId, String requestId, String requestHash,
                                                      CreateAppointmentRequest request) {
        NailAppointment existing = findAppointmentByRequest(tenantId, requestId);
        if (existing != null) {
            return new AppointmentOutcome(true, idempotentAppointment(existing, requestHash), null);
        }
        NailCustomerProfile customer = customerMapper.selectOne(Wrappers.<NailCustomerProfile>lambdaQuery()
            .eq(NailCustomerProfile::getTenantId, tenantId)
            .eq(NailCustomerProfile::getId, request.getCustomerId())
            .eq(NailCustomerProfile::getStatus, "ACTIVE")
            .last("limit 1"), false);
        if (customer == null) {
            throw new NailBusinessException(NailErrorCode.BOOKING_INPUT_INVALID, "客户不存在或不可用");
        }
        NailServiceVariant variant = variantMapper.selectOne(Wrappers.<NailServiceVariant>lambdaQuery()
            .eq(NailServiceVariant::getTenantId, tenantId)
            .eq(NailServiceVariant::getId, request.getServiceVariantId())
            .eq(NailServiceVariant::getStatus, "0")
            .last("limit 1"), false);
        if (variant == null) {
            throw new NailBusinessException(NailErrorCode.BOOKING_INPUT_INVALID, "服务价目不存在或已停用");
        }
        validateTechnician(variant, request.getTechnicianId());
        NailScheduleSlot slot = requireSlot(tenantId, request.getSlotId());
        if (!request.getTechnicianId().equals(slot.getTechnicianId())) {
            throw new NailBusinessException(NailErrorCode.BOOKING_INPUT_INVALID, "预约技师与时段不一致");
        }
        Date now = new Date();
        if (slotMapper.incrementBookedCountIfAvailable(tenantId, slot.getId(), now) == 1) {
            NailAppointment appointment = new NailAppointment();
            appointment.setTenantId(tenantId);
            appointment.setRequestId(requestId);
            appointment.setRequestHash(requestHash);
            appointment.setCustomerId(request.getCustomerId());
            appointment.setTechnicianId(request.getTechnicianId());
            appointment.setSlotId(slot.getId());
            appointment.setServiceVariantId(request.getServiceVariantId());
            appointment.setStatus("PENDING_CONFIRM");
            appointment.setAppointmentTime(slot.getStartTime());
            appointment.setRemark(StringUtils.defaultString(request.getRemark()).trim());
            appointment.setCancelReason("");
            appointment.setDelFlag("0");
            // 工具池线程没有登录上下文，框架会把 create_by/update_by 填成 -1；有操作人时显式落库
            NailOperatorContext.stampOperator(appointment, operatorProvider.currentUserId());
            appointmentMapper.insert(appointment);
            insertTransition(tenantId, appointment.getId(), "", "PENDING_CONFIRM", "",
                requestId, requestHash);
            return new AppointmentOutcome(true, toVo(appointment), null);
        }
        // 满员 → 进候补（复用 WaitlistService，幂等由 requestId 保证）
        CreateWaitlistRequest waitlistRequest = new CreateWaitlistRequest();
        waitlistRequest.setCustomerId(request.getCustomerId());
        waitlistRequest.setServiceVariantId(request.getServiceVariantId());
        waitlistRequest.setPreferredStartTime(slot.getStartTime());
        waitlistRequest.setPreferredEndTime(slot.getEndTime());
        waitlistRequest.setExpireTime(slot.getEndTime());
        WaitlistVo waitlist = waitlistService.create(requestId + "-waitlist", waitlistRequest);
        return new AppointmentOutcome(false, null, waitlist);
    }

    /** 预约结果：appointed=true 表示预约成功，否则 waitlist 有值表示已排候补。 */
    public record AppointmentOutcome(boolean appointed, AppointmentVo appointment, WaitlistVo waitlist) {
    }

    @Transactional(rollbackFor = Exception.class)
    public AppointmentVo confirm(Long appointmentId, String requestId) {
        String tenantId = requireBooking();
        String validRequestId = NailRequestIds.requireValid(requestId);
        String requestHash = BookingRequestHasher.transition(appointmentId, "CONFIRM", "");
        return lockExecutor.execute("nail:booking:appointment:" + tenantId + ":" + appointmentId,
            () -> confirmLocked(tenantId, appointmentId, validRequestId, requestHash));
    }

    /**
     * 独立事务确认（接待草稿确认专用）：预约由工具在池线程的 REQUIRES_NEW 事务里创建并已提交，
     * 而调用方（{@code AppointmentDraftService.confirm}）的外层事务早在提交前就建立了读视图
     * （MySQL REPEATABLE_READ），直接在同事务里确认会因读不到该行而误报"预约不存在"。
     * 本包装让确认以全新事务 + 全新读视图执行：失败只回滚本事务、不毒化外层，
     * 调用方的 BOOKING_FAILED 转人工路径才能正常落库；幂等仍由 {@code requestId} 保证，
     * 内层先提交、外层随后失败时，重放会经由确认迁移的幂等检查自愈。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public AppointmentVo confirmInNewTransaction(Long appointmentId, String requestId) {
        return confirm(appointmentId, requestId);
    }

    private AppointmentVo confirmLocked(String tenantId, Long appointmentId, String validRequestId,
                                        String requestHash) {
        NailAppointmentTransition repeated = findTransitionByRequest(tenantId, validRequestId);
        if (repeated != null) {
            return repeatedTransition(repeated, appointmentId, "BOOKED", requestHash, tenantId);
        }
        NailAppointment appointment = requireAppointment(tenantId, appointmentId);
        int changed = appointmentMapper.transitionStatus(tenantId, appointmentId,
            List.of("PENDING_CONFIRM"), "BOOKED", new Date());
        if (changed != 1) {
            throw new NailBusinessException(NailErrorCode.BOOKING_STATE_INVALID);
        }
        insertTransition(tenantId, appointmentId, "PENDING_CONFIRM", "BOOKED", "",
            validRequestId, requestHash);
        appointment.setStatus("BOOKED");
        touchTaskPlanner.scheduleAppointmentReminders(tenantId, appointment, new Date());
        return toVo(appointment);
    }

    @Transactional(rollbackFor = Exception.class)
    public AppointmentVo cancel(Long appointmentId, String requestId, CancelAppointmentRequest request) {
        String tenantId = requireBooking();
        String validRequestId = NailRequestIds.requireValid(requestId);
        String reason = request.getReason().trim();
        String requestHash = BookingRequestHasher.transition(appointmentId, "CANCEL", reason);
        NailAppointmentTransition repeated = findTransitionByRequest(tenantId, validRequestId);
        if (repeated != null) {
            return repeatedTransition(repeated, appointmentId, "CANCELLED", requestHash, tenantId);
        }
        NailAppointment initial = requireAppointment(tenantId, appointmentId);
        return lockExecutor.execute(slotLockKey(tenantId, initial.getSlotId()),
            () -> cancelLocked(tenantId, appointmentId, validRequestId, requestHash, reason));
    }

    @Transactional(rollbackFor = Exception.class)
    public AppointmentVo checkin(Long appointmentId, String requestId, CheckinAppointmentRequest request) {
        String tenantId = requireBooking();
        String validRequestId = NailRequestIds.requireValid(requestId);
        int refillDays = request.getRefillCycleDays() == null
            ? properties.getDefaultRefillCycleDays() : request.getRefillCycleDays();
        String requestHash = BookingRequestHasher.checkin(appointmentId, request, refillDays);
        NailCheckin repeated = findCheckinByRequest(tenantId, validRequestId);
        if (repeated != null) {
            if (!appointmentId.equals(repeated.getAppointmentId()) || !requestHash.equals(repeated.getRequestHash())) {
                throw new NailBusinessException(NailErrorCode.BOOKING_REQUEST_CONFLICT);
            }
            return toVo(requireAppointment(tenantId, appointmentId));
        }
        return lockExecutor.execute("nail:booking:appointment:" + tenantId + ":" + appointmentId,
            () -> checkinLocked(tenantId, appointmentId, validRequestId, requestHash, refillDays, request));
    }

    @Transactional(rollbackFor = Exception.class)
    public AppointmentVo markNoShow(Long appointmentId, String requestId) {
        String tenantId = requireBooking();
        String validRequestId = NailRequestIds.requireValid(requestId);
        String requestHash = BookingRequestHasher.transition(appointmentId, "NO_SHOW", "");
        NailAppointment initial = requireAppointment(tenantId, appointmentId);
        return lockExecutor.execute(slotLockKey(tenantId, initial.getSlotId()),
            () -> markNoShowLocked(tenantId, appointmentId, validRequestId, requestHash));
    }

    private AppointmentVo createLocked(String tenantId, String requestId, String requestHash,
                                       CreateAppointmentRequest request) {
        NailAppointment existing = findAppointmentByRequest(tenantId, requestId);
        if (existing != null) {
            return idempotentAppointment(existing, requestHash);
        }
        NailCustomerProfile customer = customerMapper.selectOne(Wrappers.<NailCustomerProfile>lambdaQuery()
            .eq(NailCustomerProfile::getTenantId, tenantId)
            .eq(NailCustomerProfile::getId, request.getCustomerId())
            .eq(NailCustomerProfile::getStatus, "ACTIVE")
            .last("limit 1"), false);
        if (customer == null) {
            throw new NailBusinessException(NailErrorCode.BOOKING_INPUT_INVALID, "客户不存在或不可用");
        }
        NailServiceVariant variant = variantMapper.selectOne(Wrappers.<NailServiceVariant>lambdaQuery()
            .eq(NailServiceVariant::getTenantId, tenantId)
            .eq(NailServiceVariant::getId, request.getServiceVariantId())
            .eq(NailServiceVariant::getStatus, "0")
            .last("limit 1"), false);
        if (variant == null) {
            throw new NailBusinessException(NailErrorCode.BOOKING_INPUT_INVALID, "服务价目不存在或已停用");
        }
        validateTechnician(variant, request.getTechnicianId());
        NailScheduleSlot slot = requireSlot(tenantId, request.getSlotId());
        if (!request.getTechnicianId().equals(slot.getTechnicianId())) {
            throw new NailBusinessException(NailErrorCode.BOOKING_INPUT_INVALID, "预约技师与时段不一致");
        }
        Date now = new Date();
        if (slotMapper.incrementBookedCountIfAvailable(tenantId, slot.getId(), now) != 1) {
            throw new NailBusinessException(NailErrorCode.BOOKING_SLOT_FULL);
        }
        NailAppointment appointment = new NailAppointment();
        appointment.setTenantId(tenantId);
        appointment.setRequestId(requestId);
        appointment.setRequestHash(requestHash);
        appointment.setCustomerId(request.getCustomerId());
        appointment.setTechnicianId(request.getTechnicianId());
        appointment.setSlotId(slot.getId());
        appointment.setServiceVariantId(request.getServiceVariantId());
        appointment.setStatus("PENDING_CONFIRM");
        appointment.setAppointmentTime(slot.getStartTime());
        appointment.setRemark(StringUtils.defaultString(request.getRemark()).trim());
        appointment.setCancelReason("");
        appointment.setDelFlag("0");
        // 工具池线程没有登录上下文，框架会把 create_by/update_by 填成 -1；有操作人时显式落库
        NailOperatorContext.stampOperator(appointment, operatorProvider.currentUserId());
        appointmentMapper.insert(appointment);
        insertTransition(tenantId, appointment.getId(), "", "PENDING_CONFIRM", "",
            requestId, requestHash);
        return toVo(appointment);
    }

    private AppointmentVo cancelLocked(String tenantId, Long appointmentId, String requestId,
                                       String requestHash, String reason) {
        NailAppointmentTransition repeated = findTransitionByRequest(tenantId, requestId);
        if (repeated != null) {
            return repeatedTransition(repeated, appointmentId, "CANCELLED", requestHash, tenantId);
        }
        NailAppointment appointment = requireAppointment(tenantId, appointmentId);
        if ("CANCELLED".equals(appointment.getStatus())) {
            return toVo(appointment);
        }
        String fromStatus = appointment.getStatus();
        Date now = new Date();
        if (appointmentMapper.cancelIfActive(tenantId, appointmentId, reason, now) != 1) {
            throw new NailBusinessException(NailErrorCode.BOOKING_STATE_INVALID);
        }
        if (slotMapper.decrementBookedCountIfPositive(tenantId, appointment.getSlotId(), now) != 1) {
            throw new IllegalStateException("Appointment capacity invariant violated during cancellation");
        }
        insertTransition(tenantId, appointmentId, fromStatus, "CANCELLED", reason, requestId, requestHash);
        touchTaskPlanner.cancelAppointmentReminders(tenantId, appointmentId, "预约已取消：" + reason, now);
        appointment.setStatus("CANCELLED");
        appointment.setCancelReason(reason);
        notifyWaitlistOnRelease(tenantId, appointment.getSlotId(), appointment.getServiceVariantId(), now);
        return toVo(appointment);
    }

    /**
     * 释放名额后，通知候补队列中下一位匹配的客户。任何异常都不阻断取消流程。
     */
    private void notifyWaitlistOnRelease(String tenantId, Long slotId, Long serviceVariantId, Date now) {
        try {
            NailScheduleSlot slot = slotMapper.selectById(slotId);
            if (slot != null) {
                waitlistService.notifyNext(tenantId, slot, serviceVariantId);
            }
        } catch (RuntimeException failure) {
            log.warn("Waitlist notify failed after slot release, tenantId={}, slotId={}", tenantId, slotId, failure);
        }
    }

    private AppointmentVo checkinLocked(String tenantId, Long appointmentId, String requestId,
                                        String requestHash, int refillDays, CheckinAppointmentRequest request) {
        NailCheckin repeated = findCheckinByRequest(tenantId, requestId);
        if (repeated != null) {
            if (!appointmentId.equals(repeated.getAppointmentId()) || !requestHash.equals(repeated.getRequestHash())) {
                throw new NailBusinessException(NailErrorCode.BOOKING_REQUEST_CONFLICT);
            }
            return toVo(requireAppointment(tenantId, appointmentId));
        }
        NailAppointment appointment = requireAppointment(tenantId, appointmentId);
        Date now = new Date();
        if (appointmentMapper.transitionStatus(tenantId, appointmentId, List.of("BOOKED"), "CHECKED_IN", now) != 1) {
            throw new NailBusinessException(NailErrorCode.BOOKING_STATE_INVALID);
        }
        Long operatorId = operatorProvider.currentUserId();
        NailCheckin checkin = new NailCheckin();
        checkin.setTenantId(tenantId);
        checkin.setAppointmentId(appointmentId);
        checkin.setCustomerId(appointment.getCustomerId());
        checkin.setCheckinTime(now);
        checkin.setOperatorId(operatorId);
        checkin.setRequestId(requestId);
        checkin.setRequestHash(requestHash);
        checkin.setRemark(StringUtils.defaultString(request.getRemark()).trim());
        checkinMapper.insert(checkin);

        NailConsumeLog consume = new NailConsumeLog();
        consume.setTenantId(tenantId);
        consume.setCheckinId(checkin.getId());
        consume.setAppointmentId(appointmentId);
        consume.setCustomerId(appointment.getCustomerId());
        consume.setServiceVariantId(appointment.getServiceVariantId());
        consume.setAmountCent(request.getAmountCent());
        consume.setConsumedTime(now);
        consume.setRefillCycleDays(refillDays);
        consume.setOperatorId(operatorId);
        consume.setRequestId(requestId);
        consumeLogMapper.insert(consume);

        Date nextRefill = Date.from(now.toInstant().plus(refillDays, ChronoUnit.DAYS));
        if (customerMapper.recordVisit(tenantId, appointment.getCustomerId(), request.getAmountCent(), now, nextRefill) != 1) {
            throw new NailBusinessException(NailErrorCode.BOOKING_INPUT_INVALID, "客户档案不存在或已停用");
        }
        touchTaskPlanner.cancelAppointmentReminders(tenantId, appointmentId, "客户已到店核销", now);
        touchTaskPlanner.scheduleRefillReminder(tenantId, appointment, nextRefill, now);
        insertTransition(tenantId, appointmentId, "BOOKED", "CHECKED_IN", "到店核销",
            requestId, requestHash);
        appointment.setStatus("CHECKED_IN");
        return toVo(appointment);
    }

    private AppointmentVo markNoShowLocked(String tenantId, Long appointmentId, String requestId,
                                           String requestHash) {
        NailAppointmentTransition repeated = findTransitionByRequest(tenantId, requestId);
        if (repeated != null) {
            return repeatedTransition(repeated, appointmentId, "NO_SHOW", requestHash, tenantId);
        }
        NailAppointment appointment = requireAppointment(tenantId, appointmentId);
        Date now = new Date();
        if (appointment.getAppointmentTime() != null && appointment.getAppointmentTime().after(now)) {
            throw new NailBusinessException(NailErrorCode.BOOKING_STATE_INVALID, "预约时间到达后才能标记爽约");
        }
        if (appointmentMapper.transitionStatus(tenantId, appointmentId, List.of("BOOKED"), "NO_SHOW", now) != 1) {
            throw new NailBusinessException(NailErrorCode.BOOKING_STATE_INVALID);
        }
        if (slotMapper.decrementBookedCountIfPositive(tenantId, appointment.getSlotId(), now) != 1) {
            throw new IllegalStateException("Appointment capacity invariant violated while marking no-show");
        }
        insertTransition(tenantId, appointmentId, "BOOKED", "NO_SHOW", "客户爽约", requestId, requestHash);
        touchTaskPlanner.cancelAppointmentReminders(tenantId, appointmentId, "客户已标记爽约", now);
        appointment.setStatus("NO_SHOW");
        notifyWaitlistOnRelease(tenantId, appointment.getSlotId(), appointment.getServiceVariantId(), now);
        return toVo(appointment);
    }

    private NailScheduleSlot requireSlot(String tenantId, Long slotId) {
        NailScheduleSlot slot = slotMapper.selectOne(Wrappers.<NailScheduleSlot>lambdaQuery()
            .eq(NailScheduleSlot::getTenantId, tenantId)
            .eq(NailScheduleSlot::getId, slotId)
            .last("limit 1"), false);
        if (slot == null) {
            throw new NailBusinessException(NailErrorCode.BOOKING_SLOT_NOT_FOUND);
        }
        return slot;
    }

    private NailAppointment requireAppointment(String tenantId, Long appointmentId) {
        NailAppointment appointment = appointmentMapper.selectOne(Wrappers.<NailAppointment>lambdaQuery()
            .eq(NailAppointment::getTenantId, tenantId)
            .eq(NailAppointment::getId, appointmentId)
            .last("limit 1"), false);
        if (appointment == null) {
            throw new NailBusinessException(NailErrorCode.BOOKING_APPOINTMENT_NOT_FOUND);
        }
        return appointment;
    }

    private NailAppointment findAppointmentByRequest(String tenantId, String requestId) {
        return appointmentMapper.selectOne(Wrappers.<NailAppointment>lambdaQuery()
            .eq(NailAppointment::getTenantId, tenantId)
            .eq(NailAppointment::getRequestId, requestId)
            .last("limit 1"), false);
    }

    private NailAppointmentTransition findTransitionByRequest(String tenantId, String requestId) {
        return transitionMapper.selectOne(Wrappers.<NailAppointmentTransition>lambdaQuery()
            .eq(NailAppointmentTransition::getTenantId, tenantId)
            .eq(NailAppointmentTransition::getRequestId, requestId)
            .last("limit 1"), false);
    }

    private NailCheckin findCheckinByRequest(String tenantId, String requestId) {
        return checkinMapper.selectOne(Wrappers.<NailCheckin>lambdaQuery()
            .eq(NailCheckin::getTenantId, tenantId)
            .eq(NailCheckin::getRequestId, requestId)
            .last("limit 1"), false);
    }

    private void insertTransition(String tenantId, Long appointmentId, String fromStatus, String toStatus,
                                  String reason, String requestId, String requestHash) {
        NailAppointmentTransition transition = new NailAppointmentTransition();
        transition.setTenantId(tenantId);
        transition.setAppointmentId(appointmentId);
        transition.setFromStatus(fromStatus);
        transition.setToStatus(toStatus);
        transition.setReason(reason);
        transition.setRequestId(requestId);
        transition.setRequestHash(requestHash);
        transition.setOperatorId(operatorProvider.currentUserId());
        transitionMapper.insert(transition);
    }

    private AppointmentVo repeatedTransition(NailAppointmentTransition transition, Long appointmentId,
                                             String toStatus, String requestHash, String tenantId) {
        if (!appointmentId.equals(transition.getAppointmentId()) || !toStatus.equals(transition.getToStatus())
            || !requestHash.equals(transition.getRequestHash())) {
            throw new NailBusinessException(NailErrorCode.BOOKING_REQUEST_CONFLICT);
        }
        return toVo(requireAppointment(tenantId, appointmentId));
    }

    private AppointmentVo idempotentAppointment(NailAppointment appointment, String requestHash) {
        if (!requestHash.equals(appointment.getRequestHash())) {
            throw new NailBusinessException(NailErrorCode.BOOKING_REQUEST_CONFLICT);
        }
        return toVo(appointment);
    }

    private void validateTechnician(NailServiceVariant variant, Long technicianId) {
        if (StringUtils.isBlank(variant.getTechnicianIdsJson())) {
            return;
        }
        try {
            List<Long> allowed = objectMapper.readValue(variant.getTechnicianIdsJson(), new TypeReference<>() { });
            if (!allowed.isEmpty() && !allowed.contains(technicianId)) {
                throw new NailBusinessException(NailErrorCode.BOOKING_INPUT_INVALID, "该技师不能提供所选服务");
            }
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("Invalid technician assignment stored for service variant", failure);
        }
    }

    private static void validateQueryRange(AppointmentQuery query) {
        if ((query.getFrom() == null) != (query.getTo() == null)) {
            throw new NailBusinessException(NailErrorCode.BOOKING_INPUT_INVALID, "查询开始和结束时间必须同时提供");
        }
        if (query.getFrom() != null) {
            ScheduleSlotService.validateRange(query.getFrom(), query.getTo(), java.time.Duration.ofDays(366), "查询");
        }
    }

    private AppointmentVo toVo(NailAppointment appointment) {
        return AppointmentVo.builder()
            .id(appointment.getId()).customerId(appointment.getCustomerId())
            .technicianId(appointment.getTechnicianId()).slotId(appointment.getSlotId())
            .serviceVariantId(appointment.getServiceVariantId()).status(appointment.getStatus())
            .appointmentTime(appointment.getAppointmentTime()).remark(appointment.getRemark())
            .cancelReason(appointment.getCancelReason()).createTime(appointment.getCreateTime())
            .updateTime(appointment.getUpdateTime()).build();
    }

    private String requireBooking() {
        return featureGuard.requireFeature(NailConstants.FEATURE_BOOKING);
    }

    private static String slotLockKey(String tenantId, Long slotId) {
        return "nail:booking:slot:" + tenantId + ":" + slotId;
    }
}
