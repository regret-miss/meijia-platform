package org.ruoyi.nail.shared.security;

import lombok.RequiredArgsConstructor;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.organization.service.TenantFeatureService;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class TenantFeatureGuard {

    private final TenantFeatureService featureService;

    public String requireFeature(String featureCode) {
        String tenantId = TenantHelper.getTenantId();
        if (tenantId == null || tenantId.isBlank()) {
            throw new NailBusinessException(NailErrorCode.TENANT_ACCESS_DENIED);
        }
        if (!featureService.isEnabled(tenantId, featureCode)) {
            throw new NailBusinessException(NailErrorCode.FEATURE_DISABLED);
        }
        return tenantId;
    }
}
