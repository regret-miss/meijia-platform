package org.ruoyi.nail.reception.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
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
import org.ruoyi.nail.reception.tool.ReceptionToolResult;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;

import java.util.Date;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class AppointmentDraftServiceTest {
    @Mock private NailAppointmentDraftMapper draftMapper;
    @Mock private NailAppointmentDraftTransitionMapper transitionMapper;
    @Mock private NailConversationMapper conversationMapper;
    @Mock private NailConversationTransitionMapper conversationTransitionMapper;
    @Mock private NailHandoffTaskMapper handoffMapper;
    @Mock private NailCustomerProfileMapper customerMapper;
    @Mock private NailServiceVariantMapper variantMapper;
    @Mock private NailServiceMapper serviceMapper;
    @Mock private NailScheduleSlotMapper slotMapper;
    @Mock private AppointmentService appointmentService;
    @Mock private ReceptionToolRegistry toolRegistry;
    @Mock private ReceptionPolicyEngine policyEngine;
    @Mock private ReceptionConversationLockExecutor lockExecutor;
    @Mock private TenantFeatureGuard featureGuard;
    @Mock private NailOperatorProvider operatorProvider;

    @BeforeAll
    static void metadata() {
        init(NailAppointmentDraft.class, "appointmentDraftTest");
        init(NailAppointmentDraftTransition.class, "appointmentDraftTransitionTest");
        init(NailConversation.class, "appointmentDraftConversationTest");
        init(NailConversationTransition.class, "appointmentDraftConversationTransitionTest");
        init(NailHandoffTask.class, "appointmentDraftHandoffTest");
        init(NailCustomerProfile.class, "appointmentDraftCustomerTest");
        init(NailServiceVariant.class, "appointmentDraftVariantTest");
        init(NailService.class, "appointmentDraftServiceTest");
        init(NailScheduleSlot.class, "appointmentDraftSlotTest");
    }

    @Test
    void completeSnapshotEntersWaitConfirmAndReturnsStructuredEcho() {
        fixture();
        when(draftMapper.selectOne(any(), eq(false))).thenReturn(null);
        when(draftMapper.insert(any(NailAppointmentDraft.class))).thenAnswer(invocation -> {
            NailAppointmentDraft value = invocation.getArgument(0);
            value.setId(90L);
            return 1;
        });
        AppointmentDraftService service = service();

        AppointmentDraftVo result = service.update(40L, "draft-update-0001",
            new UpdateAppointmentDraftRequest(0, 10L, 20L, 30L, 40L, "靠窗"));

        assertEquals(AppointmentDraftStatus.WAIT_CONFIRM, result.status());
        assertEquals("基础护理", result.serviceName());
        assertEquals("标准款", result.variantName());
        assertEquals(8800, result.priceCent());
        assertNotNull(result.confirmationToken());
        verify(transitionMapper).insert(any(NailAppointmentDraftTransition.class));
    }

    @Test
    void changingAnySnapshotFieldInvalidatesOldConfirmation() {
        fixture();
        NailAppointmentDraft current = draft("a".repeat(64), 3, "旧备注");
        NailAppointmentDraft updated = draft("b".repeat(64), 4, "新备注");
        when(draftMapper.selectOne(any(), eq(false))).thenReturn(current, current, updated);
        when(draftMapper.update(any(), any())).thenReturn(1);
        AppointmentDraftService service = service();

        AppointmentDraftVo result = service.update(40L, "draft-update-0002",
            new UpdateAppointmentDraftRequest(3, 10L, 20L, 30L, 40L, "新备注"));

        assertEquals(4, result.version());
        assertNotEquals(current.getConfirmationHash(), result.confirmationToken());
    }

    @Test
    void repeatedConfirmationOfBookedDraftDoesNotInvokeAppointmentTool() {
        fixture();
        String token = "c".repeat(64);
        NailAppointmentDraft booked = draft(token, 5, "");
        booked.setStatus(AppointmentDraftStatus.BOOKED);
        booked.setAppointmentId(600L);
        when(draftMapper.selectOne(any(), eq(false))).thenReturn(booked);
        AppointmentDraftService service = service();

        AppointmentDraftVo result = service.confirm(40L, "draft-confirm-001",
            new ConfirmAppointmentDraftRequest(token));

        assertEquals(600L, result.appointmentId());
        verify(toolRegistry, never()).execute(any(), any());
        verify(transitionMapper).insert(any(NailAppointmentDraftTransition.class));
    }

    /**
     * 自动预约关闭时工具回报"需人工确认"：确认必须落成转人工 + 草稿保持 WAIT_CONFIRM，
     * 不能被记成 BOOKING_FAILED——否则店员会被告知系统故障，而实际只是等人工确认。
     */
    @Test
    void manualConfirmationResultHandsOffInsteadOfBookingFailure() {
        fixture();
        AtomicReference<NailAppointmentDraft> stored = new AtomicReference<>();
        when(draftMapper.selectOne(any(), eq(false))).thenAnswer(invocation -> stored.get());
        when(draftMapper.insert(any(NailAppointmentDraft.class))).thenAnswer(invocation -> {
            NailAppointmentDraft value = invocation.getArgument(0);
            value.setId(90L);
            stored.set(value);
            return 1;
        });
        when(conversationMapper.update(any(), any())).thenReturn(1);
        when(toolRegistry.execute(eq(ReceptionCapability.CREATE_APPOINTMENT), any()))
            .thenReturn(ReceptionToolResult.manualConfirmation("预约需店员人工确认。"));
        AppointmentDraftService service = service();

        AppointmentDraftVo created = service.update(40L, "draft-update-0003",
            new UpdateAppointmentDraftRequest(0, 10L, 20L, 30L, 40L, "靠窗"));
        assertNotNull(created.confirmationToken());

        AppointmentDraftVo result = service.confirm(40L, "draft-confirm-0003",
            new ConfirmAppointmentDraftRequest(created.confirmationToken()));

        assertEquals(AppointmentDraftStatus.WAIT_CONFIRM, result.status());
        assertNull(result.appointmentId());
        // 零业务写入：既不创建/确认预约，草稿版本与状态也不动
        verify(appointmentService, never()).createWithWaitlistFallback(any(), any());
        verify(appointmentService, never()).confirm(any(), any());
        verify(draftMapper, never()).update(any(), any());
        verify(handoffMapper).insert(any(NailHandoffTask.class));
        ArgumentCaptor<NailAppointmentDraftTransition> transitions =
            ArgumentCaptor.forClass(NailAppointmentDraftTransition.class);
        verify(transitionMapper, times(2)).insert(transitions.capture());
        assertEquals("MANUAL_CONFIRM_REQUIRED", transitions.getValue().getAction());
    }

    private void fixture() {
        when(featureGuard.requireFeature(anyString())).thenReturn("tenant-a");
        when(operatorProvider.currentUserId()).thenReturn(7L);
        when(lockExecutor.execute(anyString(), any())).thenAnswer(invocation -> {
            Supplier<?> action = invocation.getArgument(1);
            return action.get();
        });
        NailConversation conversation = new NailConversation();
        conversation.setId(40L);
        conversation.setTenantId("tenant-a");
        conversation.setStatus("AI_ACTIVE");
        when(conversationMapper.selectOne(any(), eq(false))).thenReturn(conversation);

        NailCustomerProfile customer = new NailCustomerProfile();
        customer.setId(10L);
        when(customerMapper.selectOne(any(), eq(false))).thenReturn(customer);
        NailService service = new NailService();
        service.setId(15L);
        service.setName("基础护理");
        when(serviceMapper.selectOne(any(), eq(false))).thenReturn(service);
        NailServiceVariant variant = new NailServiceVariant();
        variant.setId(20L);
        variant.setServiceId(15L);
        variant.setName("标准款");
        variant.setPriceCent(8800);
        when(variantMapper.selectOne(any(), eq(false))).thenReturn(variant);
        NailScheduleSlot slot = new NailScheduleSlot();
        slot.setId(40L);
        slot.setTechnicianId(30L);
        slot.setStartTime(new Date(System.currentTimeMillis() + 3_600_000));
        slot.setEndTime(new Date(System.currentTimeMillis() + 7_200_000));
        when(slotMapper.selectOne(any(), eq(false))).thenReturn(slot);
    }

    private AppointmentDraftService service() {
        return new AppointmentDraftService(draftMapper, transitionMapper, conversationMapper,
            conversationTransitionMapper, handoffMapper, customerMapper, variantMapper, serviceMapper,
            slotMapper, appointmentService, toolRegistry, policyEngine, lockExecutor, new ReceptionProperties(),
            featureGuard, operatorProvider);
    }

    private static NailAppointmentDraft draft(String confirmationHash, int version, String remark) {
        NailAppointmentDraft draft = new NailAppointmentDraft();
        draft.setId(90L);
        draft.setTenantId("tenant-a");
        draft.setConversationId(40L);
        draft.setCustomerId(10L);
        draft.setServiceVariantId(20L);
        draft.setTechnicianId(30L);
        draft.setSlotId(40L);
        draft.setRemark(remark);
        draft.setStatus(AppointmentDraftStatus.WAIT_CONFIRM);
        draft.setVersion(version);
        draft.setConfirmationHash(confirmationHash);
        draft.setExpiresTime(new Date(System.currentTimeMillis() + 60_000));
        return draft;
    }

    private static void init(Class<?> type, String namespace) {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), namespace);
        assistant.setCurrentNamespace(namespace);
        TableInfoHelper.initTableInfo(assistant, type);
    }
}
