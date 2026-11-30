package org.ruoyi.nail.booking.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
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
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.nail.booking.config.BookingProperties;
import org.ruoyi.nail.booking.domain.NailAppointment;
import org.ruoyi.nail.booking.domain.NailAppointmentTransition;
import org.ruoyi.nail.booking.domain.NailCheckin;
import org.ruoyi.nail.booking.domain.NailConsumeLog;
import org.ruoyi.nail.booking.domain.NailScheduleSlot;
import org.ruoyi.nail.booking.dto.AppointmentQuery;
import org.ruoyi.nail.booking.dto.CancelAppointmentRequest;
import org.ruoyi.nail.booking.dto.CheckinAppointmentRequest;
import org.ruoyi.nail.booking.dto.CreateAppointmentRequest;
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
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;
import org.ruoyi.nail.touch.service.TouchTaskPlanner;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class AppointmentServiceTest {

    private static final String CREATE_REQUEST_ID = "appointment-00001";
    private static final String CANCEL_REQUEST_ID = "cancel-appointment-01";
    private static final String CHECKIN_REQUEST_ID = "checkin-appoint-01";
    private static final String NO_SHOW_REQUEST_ID = "noshow-appoint-001";

    @Mock private NailAppointmentMapper appointmentMapper;
    @Mock private NailAppointmentTransitionMapper transitionMapper;
    @Mock private NailScheduleSlotMapper slotMapper;
    @Mock private NailCheckinMapper checkinMapper;
    @Mock private NailConsumeLogMapper consumeLogMapper;
    @Mock private NailCustomerProfileMapper customerMapper;
    @Mock private NailServiceVariantMapper variantMapper;
    @Mock private TenantFeatureGuard featureGuard;
    @Mock private NailOperatorProvider operatorProvider;
    @Mock private BookingLockExecutor lockExecutor;
    @Mock private TouchTaskPlanner touchTaskPlanner;
    @Mock private WaitlistService waitlistService;

    private AppointmentService service;

    @BeforeAll
    static void metadata() {
        init(NailAppointment.class, "appointmentTest");
        init(NailAppointmentTransition.class, "appointmentTransitionTest");
        init(NailScheduleSlot.class, "appointmentSlotTest");
        init(NailCheckin.class, "appointmentCheckinTest");
        init(NailConsumeLog.class, "appointmentConsumeTest");
        init(NailCustomerProfile.class, "appointmentCustomerTest");
        init(NailServiceVariant.class, "appointmentVariantTest");
    }

    @BeforeEach
    void setUp() {
        when(featureGuard.requireFeature("nail.booking")).thenReturn("tenant-a");
        // 列表类用例不经过锁执行器，宽限该桩避免严格模式把未使用桩判为失败
        lenient().when(lockExecutor.execute(anyString(), any())).thenAnswer(invocation ->
            ((Supplier<?>) invocation.getArgument(1)).get());
        BookingProperties properties = new BookingProperties();
        properties.setDefaultRefillCycleDays(21);
        service = new AppointmentService(appointmentMapper, transitionMapper, slotMapper, checkinMapper,
            consumeLogMapper, customerMapper, variantMapper, featureGuard, operatorProvider,
            lockExecutor, properties, new ObjectMapper(), touchTaskPlanner, waitlistService);
    }

    @Test
    void createUsesAtomicCapacityUpdateAndWritesInitialTransition() {
        when(customerMapper.selectOne(any(), eq(false))).thenReturn(activeCustomer());
        when(variantMapper.selectOne(any(), eq(false))).thenReturn(activeVariant("[7]"));
        when(slotMapper.selectOne(any(), eq(false))).thenReturn(openSlot());
        when(slotMapper.incrementBookedCountIfAvailable(eq("tenant-a"), eq(90L), any(Date.class))).thenReturn(1);
        when(operatorProvider.currentUserId()).thenReturn(5L);
        when(appointmentMapper.insert(any(NailAppointment.class))).thenAnswer(invocation -> {
            NailAppointment appointment = invocation.getArgument(0);
            appointment.setId(100L);
            return 1;
        });

        assertEquals(100L, service.create(CREATE_REQUEST_ID, createRequest()).getId());

        ArgumentCaptor<NailAppointment> appointment = ArgumentCaptor.forClass(NailAppointment.class);
        verify(appointmentMapper).insert(appointment.capture());
        assertEquals("tenant-a", appointment.getValue().getTenantId());
        assertEquals("PENDING_CONFIRM", appointment.getValue().getStatus());
        assertEquals(openSlot().getStartTime(), appointment.getValue().getAppointmentTime());
        // 有操作人时必须显式落审计字段：工具池线程上框架只会填 -1（无用户）
        assertEquals(5L, appointment.getValue().getCreateBy());
        assertEquals(5L, appointment.getValue().getUpdateBy());
        verify(transitionMapper).insert(any(NailAppointmentTransition.class));
    }

    /** 接待工具（人工确认后）走的是 createWithWaitlistFallback：同一套审计补全必须生效。 */
    @Test
    void createWithWaitlistFallbackStampsTheOperatorOnTheAppointment() {
        when(customerMapper.selectOne(any(), eq(false))).thenReturn(activeCustomer());
        when(variantMapper.selectOne(any(), eq(false))).thenReturn(activeVariant("[7]"));
        when(slotMapper.selectOne(any(), eq(false))).thenReturn(openSlot());
        when(slotMapper.incrementBookedCountIfAvailable(eq("tenant-a"), eq(90L), any(Date.class))).thenReturn(1);
        when(operatorProvider.currentUserId()).thenReturn(5L);
        when(appointmentMapper.insert(any(NailAppointment.class))).thenAnswer(invocation -> {
            NailAppointment appointment = invocation.getArgument(0);
            appointment.setId(102L);
            return 1;
        });

        AppointmentService.AppointmentOutcome outcome =
            service.createWithWaitlistFallback("appointment-00003", createRequest());

        assertTrue(outcome.appointed());
        ArgumentCaptor<NailAppointment> appointment = ArgumentCaptor.forClass(NailAppointment.class);
        verify(appointmentMapper).insert(appointment.capture());
        assertEquals(5L, appointment.getValue().getCreateBy());
        assertEquals(5L, appointment.getValue().getUpdateBy());
    }

    /** 没有操作人（定时任务/纯 AI 线程）时服务层不做任何覆盖，保留框架的"无用户"语义。 */
    @Test
    void createDoesNotTouchAuditFieldsWhenNoOperatorIsBound() {
        when(customerMapper.selectOne(any(), eq(false))).thenReturn(activeCustomer());
        when(variantMapper.selectOne(any(), eq(false))).thenReturn(activeVariant("[7]"));
        when(slotMapper.selectOne(any(), eq(false))).thenReturn(openSlot());
        when(slotMapper.incrementBookedCountIfAvailable(eq("tenant-a"), eq(90L), any(Date.class))).thenReturn(1);
        // Mockito 对未打桩的 Long 返回 0，这里必须显式声明"没有操作人"
        when(operatorProvider.currentUserId()).thenReturn(null);
        when(appointmentMapper.insert(any(NailAppointment.class))).thenAnswer(invocation -> {
            NailAppointment appointment = invocation.getArgument(0);
            appointment.setId(103L);
            return 1;
        });

        service.create("appointment-00004", createRequest());

        ArgumentCaptor<NailAppointment> appointment = ArgumentCaptor.forClass(NailAppointment.class);
        verify(appointmentMapper).insert(appointment.capture());
        assertNull(appointment.getValue().getCreateBy());
        assertNull(appointment.getValue().getUpdateBy());
    }

    @Test
    void fullSlotDoesNotPersistAppointment() {
        when(customerMapper.selectOne(any(), eq(false))).thenReturn(activeCustomer());
        when(variantMapper.selectOne(any(), eq(false))).thenReturn(activeVariant("[]"));
        when(slotMapper.selectOne(any(), eq(false))).thenReturn(openSlot());
        when(slotMapper.incrementBookedCountIfAvailable(eq("tenant-a"), eq(90L), any(Date.class))).thenReturn(0);

        NailBusinessException error = assertThrows(NailBusinessException.class,
            () -> service.create(CREATE_REQUEST_ID, createRequest()));

        assertEquals(NailErrorCode.BOOKING_SLOT_FULL, error.getErrorCode());
        verify(appointmentMapper, never()).insert(any(NailAppointment.class));
        verify(transitionMapper, never()).insert(any(NailAppointmentTransition.class));
    }

    @Test
    void oneHundredConcurrentCreatesNeverExceedSlotCapacity() throws Exception {
        int capacity = 7;
        AtomicInteger bookedCount = new AtomicInteger();
        AtomicLong appointmentIds = new AtomicLong(1_000L);
        CountDownLatch start = new CountDownLatch(1);

        when(customerMapper.selectOne(any(), eq(false))).thenReturn(activeCustomer());
        when(variantMapper.selectOne(any(), eq(false))).thenReturn(activeVariant("[7]"));
        when(slotMapper.selectOne(any(), eq(false))).thenReturn(openSlot());
        when(slotMapper.incrementBookedCountIfAvailable(eq("tenant-a"), eq(90L), any(Date.class)))
            .thenAnswer(ignored -> incrementIfBelowCapacity(bookedCount, capacity));
        when(appointmentMapper.insert(any(NailAppointment.class))).thenAnswer(invocation -> {
            NailAppointment appointment = invocation.getArgument(0);
            appointment.setId(appointmentIds.incrementAndGet());
            return 1;
        });

        ExecutorService executor = Executors.newFixedThreadPool(32);
        List<Future<Boolean>> attempts = new ArrayList<>();
        try {
            for (int index = 0; index < 100; index++) {
                String requestId = "appointment-concurrent-" + String.format("%03d", index);
                attempts.add(executor.submit(() -> {
                    start.await();
                    try {
                        service.create(requestId, createRequest());
                        return true;
                    } catch (NailBusinessException failure) {
                        assertEquals(NailErrorCode.BOOKING_SLOT_FULL, failure.getErrorCode());
                        return false;
                    }
                }));
            }
            start.countDown();

            long successes = 0L;
            for (Future<Boolean> attempt : attempts) {
                if (attempt.get(10, TimeUnit.SECONDS)) {
                    successes++;
                }
            }

            assertEquals(capacity, successes);
            assertEquals(capacity, bookedCount.get());
            verify(appointmentMapper, times(capacity)).insert(any(NailAppointment.class));
            verify(transitionMapper, times(capacity)).insert(any(NailAppointmentTransition.class));
        } finally {
            executor.shutdownNow();
            executor.awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    @Test
    void cancellationReleasesCapacityExactlyAfterSuccessfulStateChange() {
        NailAppointment appointment = appointment("BOOKED");
        when(appointmentMapper.selectOne(any(), eq(false))).thenReturn(appointment);
        when(appointmentMapper.cancelIfActive(eq("tenant-a"), eq(100L), eq("客户改期"), any(Date.class)))
            .thenReturn(1);
        when(slotMapper.decrementBookedCountIfPositive(eq("tenant-a"), eq(90L), any(Date.class))).thenReturn(1);
        when(operatorProvider.currentUserId()).thenReturn(5L);
        CancelAppointmentRequest request = new CancelAppointmentRequest();
        request.setReason("客户改期");

        assertEquals("CANCELLED", service.cancel(100L, CANCEL_REQUEST_ID, request).getStatus());

        verify(slotMapper, times(1)).decrementBookedCountIfPositive(eq("tenant-a"), eq(90L), any(Date.class));
        verify(transitionMapper).insert(any(NailAppointmentTransition.class));
    }

    @Test
    void failedCancellationNeverDecrementsCapacity() {
        when(appointmentMapper.selectOne(any(), eq(false))).thenReturn(appointment("CHECKED_IN"));
        when(appointmentMapper.cancelIfActive(eq("tenant-a"), eq(100L), anyString(), any(Date.class))).thenReturn(0);
        CancelAppointmentRequest request = new CancelAppointmentRequest();
        request.setReason("错误操作");

        assertThrows(NailBusinessException.class,
            () -> service.cancel(100L, CANCEL_REQUEST_ID, request));

        verify(slotMapper, never()).decrementBookedCountIfPositive(anyString(), any(), any(Date.class));
    }

    @Test
    void checkinWritesVisitConsumeAndCustomerAggregateOnce() {
        when(appointmentMapper.selectOne(any(), eq(false))).thenReturn(appointment("BOOKED"));
        when(appointmentMapper.transitionStatus(eq("tenant-a"), eq(100L), any(), eq("CHECKED_IN"), any(Date.class)))
            .thenReturn(1);
        when(operatorProvider.currentUserId()).thenReturn(5L);
        when(checkinMapper.insert(any(NailCheckin.class))).thenAnswer(invocation -> {
            NailCheckin checkin = invocation.getArgument(0);
            checkin.setId(200L);
            return 1;
        });
        when(customerMapper.recordVisit(eq("tenant-a"), eq(12L), eq(19900), any(Date.class), any(Date.class)))
            .thenReturn(1);
        CheckinAppointmentRequest request = new CheckinAppointmentRequest();
        request.setAmountCent(19900);

        assertEquals("CHECKED_IN", service.checkin(100L, CHECKIN_REQUEST_ID, request).getStatus());

        verify(checkinMapper).insert(any(NailCheckin.class));
        ArgumentCaptor<NailConsumeLog> consume = ArgumentCaptor.forClass(NailConsumeLog.class);
        verify(consumeLogMapper).insert(consume.capture());
        assertEquals(200L, consume.getValue().getCheckinId());
        assertEquals(21, consume.getValue().getRefillCycleDays());
        verify(customerMapper).recordVisit(eq("tenant-a"), eq(12L), eq(19900), any(Date.class), any(Date.class));
        verify(transitionMapper).insert(any(NailAppointmentTransition.class));
        verify(touchTaskPlanner).cancelAppointmentReminders(eq("tenant-a"), eq(100L), anyString(), any(Date.class));
        verify(touchTaskPlanner).scheduleRefillReminder(eq("tenant-a"), any(NailAppointment.class),
            any(Date.class), any(Date.class));
    }

    @Test
    void noShowAfterAppointmentTimeReleasesCapacityOnce() {
        NailAppointment appointment = appointment("BOOKED");
        appointment.setAppointmentTime(Date.from(Instant.now().minus(1, ChronoUnit.HOURS)));
        when(appointmentMapper.selectOne(any(), eq(false))).thenReturn(appointment);
        when(appointmentMapper.transitionStatus(eq("tenant-a"), eq(100L), any(), eq("NO_SHOW"), any(Date.class)))
            .thenReturn(1);
        when(slotMapper.decrementBookedCountIfPositive(eq("tenant-a"), eq(90L), any(Date.class))).thenReturn(1);
        when(operatorProvider.currentUserId()).thenReturn(5L);

        assertEquals("NO_SHOW", service.markNoShow(100L, NO_SHOW_REQUEST_ID).getStatus());

        verify(slotMapper, times(1)).decrementBookedCountIfPositive(eq("tenant-a"), eq(90L), any(Date.class));
        verify(transitionMapper).insert(any(NailAppointmentTransition.class));
    }

    /** 缺省 pageSize 时回落 20 条，避免 PageQuery 默认的"查全部"；显式 pageSize 原样透传。 */
    @Test
    void listFallsBackToDefaultPageSizeWhenOmittedAndKeepsExplicitSize() {
        AtomicReference<Page<NailAppointment>> sent = new AtomicReference<>();
        when(appointmentMapper.selectPage(any(), any())).thenAnswer(invocation -> {
            Page<NailAppointment> page = invocation.getArgument(0);
            sent.set(page);
            return page;
        });

        service.list(new AppointmentQuery(), new PageQuery(null, 1));
        assertEquals(20, sent.get().getSize());

        service.list(new AppointmentQuery(), new PageQuery(100, 1));
        assertEquals(100, sent.get().getSize());
    }

    private static CreateAppointmentRequest createRequest() {
        CreateAppointmentRequest request = new CreateAppointmentRequest();
        request.setCustomerId(12L);
        request.setTechnicianId(7L);
        request.setSlotId(90L);
        request.setServiceVariantId(33L);
        return request;
    }

    private static NailCustomerProfile activeCustomer() {
        NailCustomerProfile customer = new NailCustomerProfile();
        customer.setId(12L);
        customer.setTenantId("tenant-a");
        customer.setStatus("ACTIVE");
        return customer;
    }

    private static NailServiceVariant activeVariant(String technicians) {
        NailServiceVariant variant = new NailServiceVariant();
        variant.setId(33L);
        variant.setTenantId("tenant-a");
        variant.setStatus("0");
        variant.setTechnicianIdsJson(technicians);
        return variant;
    }

    private static NailScheduleSlot openSlot() {
        NailScheduleSlot slot = new NailScheduleSlot();
        slot.setId(90L);
        slot.setTenantId("tenant-a");
        slot.setTechnicianId(7L);
        slot.setStatus("OPEN");
        slot.setStartTime(Date.from(Instant.parse("2030-01-01T10:00:00Z")));
        return slot;
    }

    private static NailAppointment appointment(String status) {
        NailAppointment appointment = new NailAppointment();
        appointment.setId(100L);
        appointment.setTenantId("tenant-a");
        appointment.setCustomerId(12L);
        appointment.setTechnicianId(7L);
        appointment.setSlotId(90L);
        appointment.setServiceVariantId(33L);
        appointment.setStatus(status);
        appointment.setAppointmentTime(Date.from(Instant.now().plus(1, ChronoUnit.DAYS)));
        appointment.setRemark("");
        appointment.setCancelReason("");
        return appointment;
    }

    private static void init(Class<?> type, String namespace) {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), namespace);
        assistant.setCurrentNamespace(namespace);
        TableInfoHelper.initTableInfo(assistant, type);
    }

    private static int incrementIfBelowCapacity(AtomicInteger bookedCount, int capacity) {
        while (true) {
            int current = bookedCount.get();
            if (current >= capacity) {
                return 0;
            }
            if (bookedCount.compareAndSet(current, current + 1)) {
                return 1;
            }
        }
    }
}
