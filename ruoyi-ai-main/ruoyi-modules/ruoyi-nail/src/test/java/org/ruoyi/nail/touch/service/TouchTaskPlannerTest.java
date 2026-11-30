package org.ruoyi.nail.touch.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.nail.booking.domain.NailAppointment;
import org.ruoyi.nail.customer.domain.NailChannelUser;
import org.ruoyi.nail.customer.domain.NailCustomerProfile;
import org.ruoyi.nail.customer.mapper.NailChannelUserMapper;
import org.ruoyi.nail.customer.mapper.NailCustomerProfileMapper;
import org.ruoyi.nail.organization.service.TenantFeatureService;
import org.ruoyi.nail.shared.NailConstants;
import org.ruoyi.nail.touch.config.TouchProperties;
import org.ruoyi.nail.touch.domain.NailTouchTask;
import org.ruoyi.nail.touch.mapper.NailTouchTaskMapper;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.lenient;

@Tag("dev")
@ExtendWith(MockitoExtension.class)
class TouchTaskPlannerTest {
    @Mock private NailTouchTaskMapper taskMapper;
    @Mock private NailCustomerProfileMapper customerMapper;
    @Mock private NailChannelUserMapper channelUserMapper;
    @Mock private TenantFeatureService featureService;

    private TouchTaskPlanner planner;
    private TouchProperties properties;

    @BeforeAll
    static void metadata() {
        init(NailCustomerProfile.class, "touchPlannerCustomer");
        init(NailChannelUser.class, "touchPlannerChannel");
        init(NailTouchTask.class, "touchPlannerTask");
    }

    @BeforeEach
    void setUp() {
        properties = baseProperties();
        planner = planner(properties);
        when(featureService.isEnabled("tenant-a", NailConstants.FEATURE_TOUCH)).thenReturn(true);
        when(customerMapper.selectOne(any(), eq(false))).thenReturn(customer());
        when(channelUserMapper.selectOne(any(), eq(false))).thenReturn(channel());
        lenient().when(taskMapper.insertIgnoreTask(any(NailTouchTask.class), any(Date.class))).thenReturn(1);
    }

    private TouchProperties baseProperties() {
        TouchProperties properties = new TouchProperties();
        properties.setMaxAttempts(3);
        // 默认关闭静默时段，保持既有用例的时间语义；静默行为由专项用例覆盖。
        properties.setQuietHoursEnabled(false);
        return properties;
    }

    private TouchTaskPlanner planner(TouchProperties properties) {
        return new TouchTaskPlanner(taskMapper, customerMapper, channelUserMapper,
            featureService, properties, new ObjectMapper());
    }

    @Test
    void confirmationPlansTenantScoped24hAnd2hTasks() {
        Date now = Date.from(Instant.parse("2030-01-01T00:00:00Z"));
        NailAppointment appointment = appointment(Date.from(now.toInstant().plus(30, ChronoUnit.HOURS)));

        planner.scheduleAppointmentReminders("tenant-a", appointment, now);

        ArgumentCaptor<NailTouchTask> tasks = ArgumentCaptor.forClass(NailTouchTask.class);
        verify(taskMapper, times(2)).insertIgnoreTask(tasks.capture(), eq(now));
        List<NailTouchTask> values = tasks.getAllValues();
        assertEquals(List.of("appointment:100:24h", "appointment:100:2h"),
            values.stream().map(NailTouchTask::getIdempotencyKey).toList());
        assertTrue(values.stream().allMatch(task -> "tenant-a".equals(task.getTenantId())));
        assertTrue(values.stream().allMatch(task -> "WECOM".equals(task.getChannelCode())));
        assertTrue(values.stream().allMatch(task -> task.getPayloadJson().contains("\"appointmentId\":100")));
    }

    @Test
    void lateConfirmationDoesNotSendPastReminders() {
        Date now = Date.from(Instant.parse("2030-01-01T00:00:00Z"));
        planner.scheduleAppointmentReminders("tenant-a",
            appointment(Date.from(now.toInstant().plus(90, ChronoUnit.MINUTES))), now);

        verify(taskMapper, times(0)).insertIgnoreTask(any(), any());
    }

    @Test
    void refillUsesStableAppointmentKey() {
        Date now = Date.from(Instant.parse("2030-01-01T00:00:00Z"));
        Date refill = Date.from(now.toInstant().plus(21, ChronoUnit.DAYS));

        planner.scheduleRefillReminder("tenant-a", appointment(now), refill, now);

        ArgumentCaptor<NailTouchTask> task = ArgumentCaptor.forClass(NailTouchTask.class);
        verify(taskMapper).insertIgnoreTask(task.capture(), eq(now));
        assertEquals("appointment:100:refill", task.getValue().getIdempotencyKey());
        assertEquals("REFILL_REMINDER", task.getValue().getTaskType());
        assertEquals(refill, task.getValue().getScheduledTime());
    }

    @Test
    void quietHoursShiftReminderToWindowEnd() {
        properties.setQuietHoursEnabled(true);
        planner = planner(properties);
        // 预约 10:30（本地时区），2 小时前提醒落在 08:30，处于静默窗口 22:00-09:00 内 → 平移到 09:00。
        java.time.LocalDateTime appointmentTime = java.time.LocalDateTime.of(2030, 1, 15, 10, 30);
        NailAppointment appointment = appointment(Date.from(
            appointmentTime.atZone(java.time.ZoneId.systemDefault()).toInstant()));
        Date now = Date.from(appointmentTime.minusDays(2)
            .atZone(java.time.ZoneId.systemDefault()).toInstant());

        planner.scheduleAppointmentReminders("tenant-a", appointment, now);

        ArgumentCaptor<NailTouchTask> tasks = ArgumentCaptor.forClass(NailTouchTask.class);
        verify(taskMapper, times(2)).insertIgnoreTask(tasks.capture(), eq(now));
        java.time.LocalDateTime expectedShift = java.time.LocalDateTime.of(2030, 1, 15, 9, 0);
        Date expected = Date.from(expectedShift.atZone(java.time.ZoneId.systemDefault()).toInstant());
        assertEquals(expected, tasks.getAllValues().get(1).getScheduledTime(),
            "2h 提醒应平移到静默窗口结束时刻");
    }

    @Test
    void quietHoursShiftNeverLandsAfterTheAppointment() {
        properties.setQuietHoursEnabled(true);
        planner = planner(properties);
        // 预约 08:40，2h 提醒 06:40 在静默窗口内；平移到 09:00 会晚于预约 → 保留原时间。
        java.time.LocalDateTime appointmentTime = java.time.LocalDateTime.of(2030, 1, 15, 8, 40);
        NailAppointment appointment = appointment(Date.from(
            appointmentTime.atZone(java.time.ZoneId.systemDefault()).toInstant()));
        Date now = Date.from(appointmentTime.minusDays(2)
            .atZone(java.time.ZoneId.systemDefault()).toInstant());

        planner.scheduleAppointmentReminders("tenant-a", appointment, now);

        ArgumentCaptor<NailTouchTask> tasks = ArgumentCaptor.forClass(NailTouchTask.class);
        verify(taskMapper, times(2)).insertIgnoreTask(tasks.capture(), eq(now));
        Date original = Date.from(appointmentTime.minusHours(2)
            .atZone(java.time.ZoneId.systemDefault()).toInstant());
        assertEquals(original, tasks.getAllValues().get(1).getScheduledTime(),
            "宁可在静默时段内送达，也不发预约已过期的提醒");
    }

    @Test
    void refillReminderIsShiftedOutOfQuietHoursWithoutCap() {
        properties.setQuietHoursEnabled(true);
        planner = planner(properties);
        // 补甲提醒无预约时间封顶：落点 08:00（窗口内）→ 平移到 09:00。
        Date now = Date.from(java.time.LocalDateTime.of(2030, 1, 1, 12, 0)
            .atZone(java.time.ZoneId.systemDefault()).toInstant());
        Date refill = Date.from(java.time.LocalDateTime.of(2030, 1, 22, 8, 0)
            .atZone(java.time.ZoneId.systemDefault()).toInstant());
        NailAppointment appointment = appointment(now);

        planner.scheduleRefillReminder("tenant-a", appointment, refill, now);

        ArgumentCaptor<NailTouchTask> task = ArgumentCaptor.forClass(NailTouchTask.class);
        verify(taskMapper).insertIgnoreTask(task.capture(), eq(now));
        Date expected = Date.from(java.time.LocalDateTime.of(2030, 1, 22, 9, 0)
            .atZone(java.time.ZoneId.systemDefault()).toInstant());
        assertEquals(expected, task.getValue().getScheduledTime());
    }

    @Test
    void remindersOutsideQuietHoursStayUnchanged() {
        properties.setQuietHoursEnabled(true);
        planner = planner(properties);
        // 预约 15:30，2h 提醒 13:30 不在 22:00-09:00 窗口内 → 原样排期。
        java.time.LocalDateTime appointmentTime = java.time.LocalDateTime.of(2030, 1, 15, 15, 30);
        NailAppointment appointment = appointment(Date.from(
            appointmentTime.atZone(java.time.ZoneId.systemDefault()).toInstant()));
        Date now = Date.from(appointmentTime.minusDays(2)
            .atZone(java.time.ZoneId.systemDefault()).toInstant());

        planner.scheduleAppointmentReminders("tenant-a", appointment, now);

        ArgumentCaptor<NailTouchTask> tasks = ArgumentCaptor.forClass(NailTouchTask.class);
        verify(taskMapper, times(2)).insertIgnoreTask(tasks.capture(), eq(now));
        Date untouched = Date.from(appointmentTime.minusHours(2)
            .atZone(java.time.ZoneId.systemDefault()).toInstant());
        assertEquals(untouched, tasks.getAllValues().get(1).getScheduledTime());
    }

    @Test
    void lateEveningReminderShiftsToNextMorningNotBackInTime() {
        properties.setQuietHoursEnabled(true);
        planner = planner(properties);
        // 跨天窗口（22:00-09:00）：预约 01-17 00:30（凌晨）。
        // 24h 提醒 = 01-16 00:30（凌晨段，<09:00）→ 平移到当天 09:00（早于预约 ✓）。
        // 2h 提醒 = 01-16 22:30（晚间段，>=22:00）→ 平移目标次日 09:00 晚于预约 → 封顶保留 22:30。
        java.time.LocalDateTime appointmentTime = java.time.LocalDateTime.of(2030, 1, 17, 0, 30);
        NailAppointment appointment = appointment(Date.from(
            appointmentTime.atZone(java.time.ZoneId.systemDefault()).toInstant()));
        Date now = Date.from(java.time.LocalDateTime.of(2030, 1, 15, 12, 0)
            .atZone(java.time.ZoneId.systemDefault()).toInstant());

        planner.scheduleAppointmentReminders("tenant-a", appointment, now);

        ArgumentCaptor<NailTouchTask> tasks = ArgumentCaptor.forClass(NailTouchTask.class);
        verify(taskMapper, times(2)).insertIgnoreTask(tasks.capture(), eq(now));
        java.time.ZoneId zone = java.time.ZoneId.systemDefault();
        assertEquals(java.time.LocalDateTime.of(2030, 1, 16, 9, 0).atZone(zone).toInstant(),
            tasks.getAllValues().get(0).getScheduledTime().toInstant(),
            "凌晨段提醒平移到当天窗口结束时刻");
        assertEquals(java.time.LocalDateTime.of(2030, 1, 16, 22, 30).atZone(zone).toInstant(),
            tasks.getAllValues().get(1).getScheduledTime().toInstant(),
            "晚间段提醒平移目标晚于预约时间时必须封顶保留原时间");
    }

    @Test
    void lateEveningRefillShiftsToNextMorningWithoutCap() {
        properties.setQuietHoursEnabled(true);
        planner = planner(properties);
        Date now = Date.from(java.time.LocalDateTime.of(2030, 1, 15, 10, 0)
            .atZone(java.time.ZoneId.systemDefault()).toInstant());
        Date refill = Date.from(java.time.LocalDateTime.of(2030, 1, 15, 23, 30)
            .atZone(java.time.ZoneId.systemDefault()).toInstant());

        planner.scheduleRefillReminder("tenant-a", appointment(now), refill, now);

        ArgumentCaptor<NailTouchTask> task = ArgumentCaptor.forClass(NailTouchTask.class);
        verify(taskMapper).insertIgnoreTask(task.capture(), eq(now));
        Date expected = Date.from(java.time.LocalDateTime.of(2030, 1, 16, 9, 0)
            .atZone(java.time.ZoneId.systemDefault()).toInstant());
        assertEquals(expected, task.getValue().getScheduledTime(),
            "补甲提醒不得被平移到过去的当天 09:00");
    }

    private static NailAppointment appointment(Date time) {
        NailAppointment appointment = new NailAppointment();
        appointment.setId(100L);
        appointment.setCustomerId(12L);
        appointment.setTechnicianId(7L);
        appointment.setServiceVariantId(33L);
        appointment.setAppointmentTime(time);
        return appointment;
    }

    private static NailCustomerProfile customer() {
        NailCustomerProfile customer = new NailCustomerProfile();
        customer.setId(12L);
        customer.setChannelUserId(44L);
        customer.setStatus("ACTIVE");
        return customer;
    }

    private static NailChannelUser channel() {
        NailChannelUser channel = new NailChannelUser();
        channel.setId(44L);
        channel.setChannelCode("WECOM");
        channel.setStatus("ACTIVE");
        return channel;
    }

    private static void init(Class<?> type, String namespace) {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), namespace);
        assistant.setCurrentNamespace(namespace);
        TableInfoHelper.initTableInfo(assistant, type);
    }
}
