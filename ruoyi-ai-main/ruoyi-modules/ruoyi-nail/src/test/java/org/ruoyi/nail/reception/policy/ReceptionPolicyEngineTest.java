package org.ruoyi.nail.reception.policy;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.service.ReceptionTenantModeService;
import org.ruoyi.nail.reception.tool.ReceptionCapability;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 能力门禁语义：模型可调用的只读/转人工能力按开关判定；预约创建的开关不在策略层——
 * 拦在这里会让"开关关闭 → 需人工确认"的分支不可达，人工确认路径反被调用方记成 BOOKING_FAILED。
 */
@Tag("dev")
class ReceptionPolicyEngineTest {

    private final ReceptionTenantModeService tenantModeService = mock(ReceptionTenantModeService.class);
    private final ReceptionProperties properties = new ReceptionProperties();

    private ReceptionPolicyEngine engine() {
        return new ReceptionPolicyEngine(properties, tenantModeService);
    }

    /** 默认 autoAppointmentEnabled=false 时策略层必须放行，人工闸门只由工具判定。 */
    @Test
    void createAppointmentPassesPolicyGateSoManualConfirmBranchStaysReachable() {
        assertDoesNotThrow(() -> engine().requireCapability(ReceptionCapability.CREATE_APPOINTMENT, "tenant-a"));
    }

    @Test
    void readCapabilitiesRemainAllowedUnderDefaultConfig() {
        assertDoesNotThrow(() -> {
            engine().requireCapability(ReceptionCapability.QUERY_PRICE, "tenant-a");
            engine().requireCapability(ReceptionCapability.QUERY_SCHEDULE, "tenant-a");
            engine().requireCapability(ReceptionCapability.QUERY_STORE_INFO, "tenant-a");
            engine().requireCapability(ReceptionCapability.CREATE_HANDOFF, "tenant-a");
        });
    }

    @Test
    void knowledgeQueryIsDeniedWhenRagDisabled() {
        properties.setRagEnabled(false);

        ReceptionPolicyViolationException failure = assertThrows(ReceptionPolicyViolationException.class,
            () -> engine().requireCapability(ReceptionCapability.QUERY_KNOWLEDGE, "tenant-a"));

        assertEquals("RAG_DISABLED", failure.getMessage());
    }

    @Test
    void knowledgeQueryIsDeniedForRulesOnlyTenant() {
        when(tenantModeService.isRulesOnly("tenant-a")).thenReturn(true);

        ReceptionPolicyViolationException failure = assertThrows(ReceptionPolicyViolationException.class,
            () -> engine().requireCapability(ReceptionCapability.QUERY_KNOWLEDGE, "tenant-a"));

        assertEquals("RAG_DISABLED", failure.getMessage());
    }
}