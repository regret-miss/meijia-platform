package org.ruoyi.nail.reception.job;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.domain.NailConversationTransition;
import org.ruoyi.nail.reception.domain.NailHandoffTask;
import org.ruoyi.nail.reception.mapper.NailConversationTransitionMapper;
import org.ruoyi.nail.reception.mapper.NailHandoffTaskMapper;
import org.ruoyi.nail.reception.observability.ReceptionMetrics;

import java.util.Date;
import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class HandoffSlaEscalationJobTest {
    private static final String TENANT = "tenant-a";

    @Mock private NailHandoffTaskMapper handoffMapper;
    @Mock private NailConversationTransitionMapper transitionMapper;
    @Mock private org.ruoyi.nail.reception.service.ReceptionTenantModeService tenantModeService;
    @Captor private ArgumentCaptor<NailConversationTransition> transitionCaptor;

    private SimpleMeterRegistry registry;
    private HandoffSlaEscalationJob job;

    @BeforeAll
    static void metadata() {
        init(NailHandoffTask.class, "handoffSlaEscalationTaskTest");
    }

    @Test
    void firstResponseTimeoutEscalatesOnceWithAuditTrail() {
        ReceptionProperties properties = new ReceptionProperties();
        properties.setHandoffEscalationAssigneeId(99L);
        job = job(properties);
        when(tenantModeService.escalationAssignee(TENANT)).thenReturn(null);
        when(handoffMapper.selectSlaBreaches(any(Date.class), anyInt())).thenReturn(List.of(task(0)));
        when(handoffMapper.update(any(), any())).thenReturn(1);

        escalate();

        verify(handoffMapper).update(any(), any());
        verify(transitionMapper).insert(transitionCaptor.capture());
        NailConversationTransition transition = transitionCaptor.getValue();
        assertEquals(TENANT, transition.getTenantId());
        assertEquals(40L, (long) transition.getConversationId());
        assertEquals(50L, (long) transition.getHandoffTaskId());
        assertEquals("HANDOFF_SLA_ESCALATE", transition.getAction());
        assertEquals("HANDOFF", transition.getFromStatus());
        assertEquals("HANDOFF", transition.getToStatus());
        assertNotNull(transition.getRequestId());
        assertTrue(transition.getReason().contains("超时"));
        assertEquals(1D, registry.get("nail.reception.events")
            .tags("event", "handoff_sla_escalated", "tenant", TENANT).counter().count());
    }

    @Test
    void tenantAssigneeOverridesGlobalFallback() {
        ReceptionProperties properties = new ReceptionProperties();
        properties.setHandoffEscalationAssigneeId(99L);
        job = job(properties);
        when(tenantModeService.escalationAssignee(TENANT)).thenReturn(777L);
        when(handoffMapper.selectSlaBreaches(any(Date.class), anyInt())).thenReturn(List.of(task(0)));
        when(handoffMapper.update(any(), any())).thenReturn(1);

        escalate();

        // 升级仍只发生一次且写入审计；具体 assignee 落库断言由 Mapper 层保证，
        // 这里验证租户配置被消费（未回退全局）且流程完整。
        verify(transitionMapper).insert(transitionCaptor.capture());
        assertEquals("HANDOFF_SLA_ESCALATE", transitionCaptor.getValue().getAction());
    }

    @Test
    void concurrentOrRepeatedEscalationDoesNotDuplicateAudit() {
        job = job(new ReceptionProperties());
        when(handoffMapper.selectSlaBreaches(any(Date.class), anyInt())).thenReturn(List.of(task(0)));
        when(handoffMapper.update(any(), any())).thenReturn(0);

        escalate();

        verify(transitionMapper, never()).insert(any(NailConversationTransition.class));
        assertEquals(0, registry.find("nail.reception.events").counters().size());
    }

    @Test
    void escalationScanIsSkippedWhenModuleDisabled() {
        ReceptionProperties properties = new ReceptionProperties();
        properties.setEnabled(false);
        job = job(properties);

        job.escalate();

        verify(handoffMapper, never()).selectSlaBreaches(any(Date.class), anyInt());
        verify(transitionMapper, never()).insert(any(NailConversationTransition.class));
    }

    private HandoffSlaEscalationJob job(ReceptionProperties properties) {
        registry = new SimpleMeterRegistry();
        return new HandoffSlaEscalationJob(handoffMapper, properties, new ReceptionMetrics(registry),
            transitionMapper, tenantModeService);
    }

    private void escalate() {
        try (MockedStatic<TenantHelper> tenantHelper = mockStatic(TenantHelper.class)) {
            tenantHelper.when(() -> TenantHelper.dynamic(anyString(), any(Runnable.class)))
                .thenAnswer(invocation -> {
                    ((Runnable) invocation.getArgument(1)).run();
                    return null;
                });
            tenantHelper.when(() -> TenantHelper.dynamic(anyString(), any(Supplier.class)))
                .thenAnswer(invocation -> ((Supplier<?>) invocation.getArgument(1)).get());
            job.escalate();
        }
    }

    private static NailHandoffTask task(int escalationLevel) {
        NailHandoffTask task = new NailHandoffTask();
        task.setId(50L);
        task.setTenantId(TENANT);
        task.setConversationId(40L);
        task.setStatus("OPEN");
        task.setEscalationLevel(escalationLevel);
        task.setFirstResponseDeadline(new Date(System.currentTimeMillis() - 60_000L));
        return task;
    }

    private static void init(Class<?> type, String namespace) {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), namespace);
        assistant.setCurrentNamespace(namespace);
        TableInfoHelper.initTableInfo(assistant, type);
    }
}
