package org.ruoyi.nail.booking.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.booking.config.BookingProperties;
import org.ruoyi.nail.booking.domain.NailScheduleSlot;
import org.ruoyi.nail.booking.dto.CreateScheduleSlotRequest;
import org.ruoyi.nail.booking.dto.ScheduleSlotQuery;
import org.ruoyi.nail.booking.dto.ScheduleSlotVo;
import org.ruoyi.nail.booking.lock.BookingLockExecutor;
import org.ruoyi.nail.booking.mapper.NailScheduleSlotMapper;
import org.ruoyi.nail.shared.NailConstants;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.request.NailRequestIds;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.Date;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ScheduleSlotService {

    private static final Duration MAX_SLOT_DURATION = Duration.ofHours(24);
    private static final Duration MAX_QUERY_RANGE = Duration.ofDays(90);

    private final NailScheduleSlotMapper slotMapper;
    private final TenantFeatureGuard featureGuard;
    private final BookingLockExecutor lockExecutor;
    private final BookingProperties bookingProperties;

    @Transactional(rollbackFor = Exception.class)
    public ScheduleSlotVo create(String requestId, CreateScheduleSlotRequest request) {
        String tenantId = requireBooking();
        String validRequestId = NailRequestIds.requireValid(requestId);
        validateRange(request.getStartTime(), request.getEndTime(), MAX_SLOT_DURATION, "时段");
        // 运行时兜底校验：容量上限以配置为准（默认 3），防止绕过注解校验
        if (request.getCapacity() == null || request.getCapacity() < 1
            || request.getCapacity() > bookingProperties.getMaxSlotCapacity()) {
            throw new NailBusinessException(NailErrorCode.BOOKING_INPUT_INVALID,
                "单个时段容量需在 1~" + bookingProperties.getMaxSlotCapacity() + " 之间");
        }
        String requestHash = BookingRequestHasher.schedule(request);
        NailScheduleSlot existing = findByRequest(tenantId, validRequestId);
        if (existing != null) {
            return idempotent(existing, requestHash);
        }
        String lockKey = "nail:booking:schedule:" + tenantId + ":" + request.getTechnicianId();
        return lockExecutor.execute(lockKey, () -> createLocked(tenantId, validRequestId, requestHash, request));
    }

    public List<ScheduleSlotVo> available(ScheduleSlotQuery query) {
        String tenantId = requireBooking();
        validateRange(query.getFrom(), query.getTo(), MAX_QUERY_RANGE, "查询");
        Date now = new Date();
        Date effectiveFrom = query.getFrom().after(now) ? query.getFrom() : now;
        return slotMapper.selectList(Wrappers.<NailScheduleSlot>lambdaQuery()
                .eq(NailScheduleSlot::getTenantId, tenantId)
                .eq(query.getTechnicianId() != null, NailScheduleSlot::getTechnicianId, query.getTechnicianId())
                .eq(NailScheduleSlot::getStatus, "OPEN")
                .ge(NailScheduleSlot::getStartTime, effectiveFrom)
                .lt(NailScheduleSlot::getStartTime, query.getTo())
                .apply("booked_count < capacity")
                .orderByAsc(NailScheduleSlot::getStartTime)
                .orderByAsc(NailScheduleSlot::getTechnicianId))
            .stream().map(this::toVo).toList();
    }

    private ScheduleSlotVo createLocked(String tenantId, String requestId, String requestHash,
                                        CreateScheduleSlotRequest request) {
        NailScheduleSlot existing = findByRequest(tenantId, requestId);
        if (existing != null) {
            return idempotent(existing, requestHash);
        }
        Long overlaps = slotMapper.selectCount(Wrappers.<NailScheduleSlot>lambdaQuery()
            .eq(NailScheduleSlot::getTenantId, tenantId)
            .eq(NailScheduleSlot::getTechnicianId, request.getTechnicianId())
            .eq(NailScheduleSlot::getStatus, "OPEN")
            .lt(NailScheduleSlot::getStartTime, request.getEndTime())
            .gt(NailScheduleSlot::getEndTime, request.getStartTime()));
        if (overlaps != null && overlaps > 0) {
            throw new NailBusinessException(NailErrorCode.BOOKING_SLOT_CONFLICT);
        }
        NailScheduleSlot slot = new NailScheduleSlot();
        slot.setTenantId(tenantId);
        slot.setRequestId(requestId);
        slot.setRequestHash(requestHash);
        slot.setTechnicianId(request.getTechnicianId());
        slot.setStartTime(request.getStartTime());
        slot.setEndTime(request.getEndTime());
        slot.setCapacity(request.getCapacity());
        slot.setBookedCount(0);
        slot.setStatus("OPEN");
        slot.setDelFlag("0");
        try {
            slotMapper.insert(slot);
        } catch (DuplicateKeyException conflict) {
            NailScheduleSlot raced = findByRequest(tenantId, requestId);
            if (raced != null) {
                return idempotent(raced, requestHash);
            }
            throw new NailBusinessException(NailErrorCode.BOOKING_SLOT_CONFLICT);
        }
        return toVo(slot);
    }

    private NailScheduleSlot findByRequest(String tenantId, String requestId) {
        return slotMapper.selectOne(Wrappers.<NailScheduleSlot>lambdaQuery()
            .eq(NailScheduleSlot::getTenantId, tenantId)
            .eq(NailScheduleSlot::getRequestId, requestId)
            .last("limit 1"), false);
    }

    private ScheduleSlotVo idempotent(NailScheduleSlot existing, String requestHash) {
        if (!requestHash.equals(existing.getRequestHash())) {
            throw new NailBusinessException(NailErrorCode.BOOKING_REQUEST_CONFLICT);
        }
        return toVo(existing);
    }

    private ScheduleSlotVo toVo(NailScheduleSlot slot) {
        int capacity = slot.getCapacity() == null ? 0 : slot.getCapacity();
        int booked = slot.getBookedCount() == null ? 0 : slot.getBookedCount();
        return ScheduleSlotVo.builder()
            .id(slot.getId()).technicianId(slot.getTechnicianId()).startTime(slot.getStartTime())
            .endTime(slot.getEndTime()).capacity(capacity).bookedCount(booked)
            .remainingCapacity(Math.max(0, capacity - booked)).status(slot.getStatus()).build();
    }

    private String requireBooking() {
        return featureGuard.requireFeature(NailConstants.FEATURE_BOOKING);
    }

    static void validateRange(Date from, Date to, Duration maxRange, String label) {
        if (from == null || to == null || !to.after(from)) {
            throw new NailBusinessException(NailErrorCode.BOOKING_INPUT_INVALID, label + "结束时间必须晚于开始时间");
        }
        if (Duration.between(from.toInstant(), to.toInstant()).compareTo(maxRange) > 0) {
            throw new NailBusinessException(NailErrorCode.BOOKING_INPUT_INVALID, label + "时间范围过大");
        }
    }
}
