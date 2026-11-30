package org.ruoyi.nail.reception.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.nail.booking.domain.NailScheduleSlot;
import org.ruoyi.nail.customer.domain.NailCustomerProfile;
import org.ruoyi.nail.customer.mapper.NailCustomerProfileMapper;
import org.ruoyi.nail.reception.ai.ReceptionIntentCategory;
import org.ruoyi.nail.reception.ai.ReceptionIntentResult;
import org.ruoyi.nail.reception.domain.NailAppointmentDraft;
import org.ruoyi.nail.reception.domain.NailConversation;
import org.ruoyi.nail.reception.dto.AppointmentDraftVo;
import org.ruoyi.nail.reception.mapper.NailAppointmentDraftMapper;
import org.ruoyi.nail.reception.mapper.NailConversationMapper;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 预约多轮槽位合并行为测试。
 * 客户分轮提供槽位（"我想做延长甲" → "明天下午"）时不得重复追问，槽位凑齐后一次性创建草稿。
 */
@ExtendWith(MockitoExtension.class)
@Tag("dev")
class AppointmentFlowOrchestratorTest {

    private static final String TENANT = "t1";
    private static final Long CONVERSATION_ID = 5L;
    private static final Long CUSTOMER_ID = 55L;

    @Mock private NailConversationMapper conversationMapper;
    @Mock private NailCustomerProfileMapper customerMapper;
    @Mock private NailAppointmentDraftMapper draftMapper;
    @Mock private AppointmentSlotResolver slotResolver;
    @Mock private AppointmentDraftService draftService;

    /** 测试内实现：以最短路径验证槽位暂存语义（Redis 实现另测）。 */
    private Map<String, AppointmentSlotSnapshot> store;
    private AppointmentFlowOrchestrator orchestrator;

    @BeforeEach
    void setUp() {
        store = new HashMap<>();
        AppointmentSlotMemory memory = new AppointmentSlotMemory() {
            @Override
            public void save(String tenantId, Long conversationId, AppointmentSlotSnapshot snapshot) {
                store.put(key(tenantId, conversationId), snapshot);
            }

            @Override
            public AppointmentSlotSnapshot load(String tenantId, Long conversationId) {
                return store.get(key(tenantId, conversationId));
            }

            @Override
            public void clear(String tenantId, Long conversationId) {
                store.remove(key(tenantId, conversationId));
            }
        };
        orchestrator = new AppointmentFlowOrchestrator(conversationMapper, customerMapper, draftMapper,
            slotResolver, draftService, memory);
    }

    private static String key(String tenantId, Long conversationId) {
        return tenantId + ":" + conversationId;
    }

    private void mockCustomerContext() {
        NailConversation conversation = new NailConversation();
        conversation.setChannelUserId(123L);
        lenient().when(conversationMapper.selectOne(any(), anyBoolean())).thenReturn(conversation);
        NailCustomerProfile profile = new NailCustomerProfile();
        profile.setId(CUSTOMER_ID);
        lenient().when(customerMapper.selectByChannelUserId(TENANT, 123L)).thenReturn(profile);
        lenient().when(draftMapper.selectOne(any(), anyBoolean())).thenReturn(null);
    }

    private static ReceptionIntentResult intent(String serviceType, String timePreference) {
        return new ReceptionIntentResult(ReceptionIntentCategory.APPOINTMENT_INTENT, 0.9,
            serviceType, timePreference, null, null, "test");
    }

    @Test
    void slotsProvidedAcrossTurnsAreMergedIntoOneDraft() {
        mockCustomerContext();
        NailScheduleSlot slot = mock(NailScheduleSlot.class);
        lenient().when(slot.getId()).thenReturn(900L);
        lenient().when(slot.getTechnicianId()).thenReturn(7L);
        AppointmentDraftVo draft = mock(AppointmentDraftVo.class);
        when(draftService.update(eq(CONVERSATION_ID), anyString(), any())).thenReturn(draft);

        // 轮 1：客户只说服务，未说时间
        when(slotResolver.resolve(eq(TENANT), any())).thenReturn(
            AppointmentSlotResolver.Resolved.serviceOnly(101L));
        AppointmentFlowOrchestrator.StepResult turn1 = orchestrator.orchestrate(TENANT, CONVERSATION_ID,
            intent("延长甲", null), null);

        assertEquals(AppointmentFlowOrchestrator.Step.ASK_TIME, turn1.step());
        assertEquals("延长甲", store.get(key(TENANT, CONVERSATION_ID)).serviceType());

        // 轮 2：客户只说时间；合并后槽位完整
        when(slotResolver.resolve(eq(TENANT), any())).thenAnswer(invocation -> {
            ReceptionIntentResult merged = invocation.getArgument(1);
            if ("延长甲".equals(merged.serviceType()) && "明天下午".equals(merged.timePreference())) {
                return AppointmentSlotResolver.Resolved.complete(101L, slot);
            }
            return null;
        });
        AppointmentFlowOrchestrator.StepResult turn2 = orchestrator.orchestrate(TENANT, CONVERSATION_ID,
            intent(null, "明天下午"), null);

        assertEquals(AppointmentFlowOrchestrator.Step.WAIT_CONFIRM, turn2.step());
        verify(draftService).update(eq(CONVERSATION_ID), anyString(), any());
        assertNull(store.get(key(TENANT, CONVERSATION_ID)), "草稿创建后槽位快照必须清除");
    }

    @Test
    void ambiguousServiceDoesNotPoisonSnapshot() {
        mockCustomerContext();
        // 轮 1：服务识别成功但无时间
        when(slotResolver.resolve(eq(TENANT), any())).thenReturn(
            AppointmentSlotResolver.Resolved.serviceOnly(101L));
        orchestrator.orchestrate(TENANT, CONVERSATION_ID, intent("延长甲", null), null);

        // 轮 2：客户说了个查无此服务的名字 + 时间；service 解析失败时不应覆盖已有快照
        when(slotResolver.resolve(eq(TENANT), any())).thenReturn(null);
        AppointmentFlowOrchestrator.StepResult turn2 = orchestrator.orchestrate(TENANT, CONVERSATION_ID,
            intent("不存在的款式", "明天下午"), null);

        assertEquals(AppointmentFlowOrchestrator.Step.ASK_SERVICE, turn2.step());
        assertEquals("延长甲", store.get(key(TENANT, CONVERSATION_ID)).serviceType(),
            "解析失败的新槽位不得覆盖快照中已确认的槽位");
    }
}
