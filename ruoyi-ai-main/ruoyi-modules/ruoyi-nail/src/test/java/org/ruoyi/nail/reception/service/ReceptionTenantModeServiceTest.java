package org.ruoyi.nail.reception.service;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.mapper.NailReceptionTenantModeMapper;
import org.ruoyi.nail.reception.mapper.NailReceptionTenantModeTransitionMapper;
import org.ruoyi.nail.reception.observability.ReceptionMetrics;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("dev")
class ReceptionTenantModeServiceTest {
    @Test
    void tenantModeLookupFailureFailsClosedForModelOnly() {
        NailReceptionTenantModeMapper mapper = mock(NailReceptionTenantModeMapper.class);
        when(mapper.selectMode("tenant-a")).thenThrow(new IllegalStateException("database unavailable"));
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        ReceptionTenantModeService service = new ReceptionTenantModeService(mapper,
            mock(NailReceptionTenantModeTransitionMapper.class), new ReceptionProperties(),
            mock(TenantFeatureGuard.class), mock(NailOperatorProvider.class), new ReceptionMetrics(registry));

        assertTrue(service.isRulesOnly("tenant-a"));
        assertTrue(registry.get("nail.reception.events")
            .tags("event", "tenant_mode_lookup_failed", "tenant", "tenant-a").counter().count() > 0);
    }
}
