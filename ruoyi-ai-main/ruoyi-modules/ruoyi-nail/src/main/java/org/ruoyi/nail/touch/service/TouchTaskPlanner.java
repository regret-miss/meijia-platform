package org.ruoyi.nail.touch.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.nail.booking.domain.NailAppointment;
import org.ruoyi.nail.customer.domain.NailChannelUser;
import org.ruoyi.nail.customer.domain.NailCustomerProfile;
import org.ruoyi.nail.customer.mapper.NailChannelUserMapper;
import org.ruoyi.nail.customer.mapper.NailCustomerProfileMapper;
import org.ruoyi.nail.organization.service.TenantFeatureService;
import org.ruoyi.nail.shared.NailConstants;
import org.ruoyi.nail.touch.config.TouchProperties;
import org.ruoyi.nail.touch.domain.NailTouchTask;
import org.ruoyi.nail.touch.domain.TouchTaskStatus;
import org.ruoyi.nail.touch.domain.TouchTaskType;
import org.ruoyi.nail.touch.mapper.NailTouchTaskMapper;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class TouchTaskPlanner {
    private final NailTouchTaskMapper taskMapper;
    private final NailCustomerProfileMapper customerMapper;
    private final NailChannelUserMapper channelUserMapper;
    private final TenantFeatureService featureService;
    private final TouchProperties properties;
    private final ObjectMapper objectMapper;

    public void scheduleAppointmentReminders(String tenantId, NailAppointment appointment, Date now) {
        if (!featureService.isEnabled(tenantId, NailConstants.FEATURE_TOUCH)
            || appointment.getAppointmentTime() == null || !appointment.getAppointmentTime().after(now)) {
            return;
        }
        CustomerChannel channel = requireCustomerChannel(tenantId, appointment.getCustomerId());
        scheduleBeforeAppointment(tenantId, appointment, channel, now, Duration.ofHours(24),
            TouchTaskType.APPOINTMENT_24H);
        scheduleBeforeAppointment(tenantId, appointment, channel, now, Duration.ofHours(2),
            TouchTaskType.APPOINTMENT_2H);
    }

    public void scheduleRefillReminder(String tenantId, NailAppointment appointment, Date scheduledTime, Date now) {
        if (!featureService.isEnabled(tenantId, NailConstants.FEATURE_TOUCH)
            || scheduledTime == null || !scheduledTime.after(now)) {
            return;
        }
        CustomerChannel channel = requireCustomerChannel(tenantId, appointment.getCustomerId());
        insertTask(tenantId, "appointment:" + appointment.getId() + ":refill",
            appointment.getCustomerId(), channel.channelCode(), TouchTaskType.REFILL_REMINDER,
            shiftOutOfQuietHours(scheduledTime, null, now), Map.of("appointmentId", appointment.getId(),
                "customerId", appointment.getCustomerId(), "scheduledTime", scheduledTime.getTime(),
                "externalUserId", channel.externalUserId()), now);
    }

    public void cancelAppointmentReminders(String tenantId, Long appointmentId, String reason, Date now) {
        taskMapper.cancelByIdempotencyKeys(tenantId, List.of(
            "appointment:" + appointmentId + ":24h",
            "appointment:" + appointmentId + ":2h"), safeReason(reason), now);
    }

    private void scheduleBeforeAppointment(String tenantId, NailAppointment appointment, CustomerChannel channel,
                                           Date now, Duration offset, TouchTaskType type) {
        Date scheduled = Date.from(appointment.getAppointmentTime().toInstant().minus(offset));
        if (!scheduled.after(now)) {
            return;
        }
        // 提醒平移出静默时段后不得晚于预约时间本身——宁可静默时段内送达，也不发"预约已过"的提醒。
        Date shifted = shiftOutOfQuietHours(scheduled, appointment.getAppointmentTime(), now);
        String suffix = type == TouchTaskType.APPOINTMENT_24H ? "24h" : "2h";
        insertTask(tenantId, "appointment:" + appointment.getId() + ":" + suffix,
            appointment.getCustomerId(), channel.channelCode(), type, shifted,
            Map.of("appointmentId", appointment.getId(), "customerId", appointment.getCustomerId(),
                "appointmentTime", appointment.getAppointmentTime().getTime(),
                "technicianId", appointment.getTechnicianId(),
                "serviceVariantId", appointment.getServiceVariantId(),
                "externalUserId", channel.externalUserId()), now);
    }

    /**
     * 静默时段保护：落点在 quiet-hours 窗口内的触达统一平移到窗口结束时刻。
     * 跨天窗口（如 22:00-09:00）分两段：凌晨段（<end）平移到当天 end；
     * 晚间段（>=start）平移到次日 end——否则会把提醒提前十几个小时甚至发到过去。
     * cap 用于预约提醒：若平移后会晚于预约时间，则保留原时间（宁迟勿失）。
     */
    private Date shiftOutOfQuietHours(Date scheduled, Date cap, Date now) {
        if (!properties.isQuietHoursEnabled()) {
            return scheduled;
        }
        ZoneId zone = ZoneId.systemDefault();
        LocalDate date = scheduled.toInstant().atZone(zone).toLocalDate();
        LocalTime time = scheduled.toInstant().atZone(zone).toLocalTime();
        if (!properties.inQuietHours(time)) {
            return scheduled;
        }
        LocalTime end = properties.getQuietHoursEnd();
        if (properties.getQuietHoursStart().isAfter(end)
            && !time.isBefore(properties.getQuietHoursStart())) {
            date = date.plusDays(1);
        }
        Date shifted = Date.from(java.time.LocalDateTime.of(date, end).atZone(zone).toInstant());
        if (!shifted.after(now) || (cap != null && shifted.after(cap))) {
            return scheduled;
        }
        return shifted;
    }

    /**
     * 候补转正通知：有空位释放时，通知候补队列里的下一位客户。
     * 幂等 key 用 waitlist id，避免重复通知同一候补。
     */
    public void scheduleWaitlistNotify(String tenantId, Long waitlistId, Long customerId,
                                        Date notifyTime, Date now) {
        if (!featureService.isEnabled(tenantId, NailConstants.FEATURE_TOUCH)) {
            return;
        }
        CustomerChannel channel = requireCustomerChannel(tenantId, customerId);
        insertTask(tenantId, "waitlist:" + waitlistId + ":notify",
            customerId, channel.channelCode(), TouchTaskType.WAITLIST_NOTIFY, notifyTime,
            Map.of("waitlistId", waitlistId, "customerId", customerId,
                "externalUserId", channel.externalUserId()), now);
    }

    /**
     * 沉睡客户唤醒：为沉睡候选客户创建 DORMANT_WAKEUP 触达任务。
     * 幂等 key 由调用方按频率窗口提供（同一窗口内同一客户至多一条），
     * 发送内容按渠道网关的 taskType 文案渲染。
     */
    public void scheduleDormantWakeup(String tenantId, Long customerId, String windowKey, Date now) {
        if (!featureService.isEnabled(tenantId, NailConstants.FEATURE_TOUCH)) {
            return;
        }
        CustomerChannel channel = requireCustomerChannel(tenantId, customerId);
        insertTask(tenantId, "dormant:" + customerId + ":" + windowKey,
            customerId, channel.channelCode(), TouchTaskType.DORMANT_WAKEUP,
            shiftOutOfQuietHours(now, null, now),
            Map.of("customerId", customerId,
                "externalUserId", channel.externalUserId()), now);
    }

    private void insertTask(String tenantId, String idempotencyKey, Long customerId, String channelCode,
                            TouchTaskType taskType, Date scheduledTime, Map<String, Object> payload, Date now) {
        NailTouchTask task = new NailTouchTask();
        task.setId(IdWorker.getId());
        task.setTenantId(tenantId);
        task.setIdempotencyKey(idempotencyKey);
        task.setCustomerId(customerId);
        task.setChannelCode(channelCode);
        task.setTaskType(taskType.name());
        task.setScheduledTime(scheduledTime);
        task.setStatus(TouchTaskStatus.PENDING.name());
        task.setAttemptCount(0);
        task.setMaxAttempts(properties.getMaxAttempts());
        task.setFailureReason("");
        task.setCancelReason("");
        task.setPayloadJson(toJson(payload));
        int inserted = taskMapper.insertIgnoreTask(task, now);
        if (inserted == 0) {
            log.debug("Touch task already planned, tenantId={}, key={}", tenantId, idempotencyKey);
        }
    }

    private CustomerChannel requireCustomerChannel(String tenantId, Long customerId) {
        NailCustomerProfile customer = customerMapper.selectOne(Wrappers.<NailCustomerProfile>lambdaQuery()
            .eq(NailCustomerProfile::getTenantId, tenantId)
            .eq(NailCustomerProfile::getId, customerId)
            .eq(NailCustomerProfile::getStatus, "ACTIVE")
            .last("limit 1"), false);
        if (customer == null) {
            throw new IllegalStateException("Cannot plan touch task for a missing customer");
        }
        NailChannelUser channelUser = channelUserMapper.selectOne(Wrappers.<NailChannelUser>lambdaQuery()
            .eq(NailChannelUser::getTenantId, tenantId)
            .eq(NailChannelUser::getId, customer.getChannelUserId())
            .eq(NailChannelUser::getStatus, "ACTIVE")
            .last("limit 1"), false);
        if (channelUser == null) {
            throw new IllegalStateException("Cannot plan touch task without an active customer channel");
        }
        return new CustomerChannel(channelUser.getChannelCode(),
            channelUser.getExternalUserId() == null ? "" : channelUser.getExternalUserId());
    }

    private String toJson(Map<String, Object> payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Unable to serialize touch payload", exception);
        }
    }

    private static String safeReason(String reason) {
        if (reason == null || reason.isBlank()) {
            return "关联预约已终止";
        }
        String value = reason.trim();
        return value.length() <= 500 ? value : value.substring(0, 500);
    }

    private record CustomerChannel(String channelCode, String externalUserId) {
    }
}

