package org.ruoyi.nail.organization.controller;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.organization.domain.NailTenantFeature;
import org.ruoyi.nail.organization.mapper.NailTenantFeatureMapper;
import org.ruoyi.nail.organization.service.TenantFeatureService;
import org.ruoyi.nail.shared.NailConstants;
import org.ruoyi.nail.shared.exception.NailExceptionHandler;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 管理端功能开关的 HTTP 契约：租户与操作人只能来自会话，请求里带的 tenantId/actorId 一律不生效。
 */
@Tag("dev")
class NailOrganizationAdminControllerTest {

    private static final String TOGGLE_BODY = "{\"enabled\":true,\"remark\":\"试点门店\",\"tenantId\":\"tenant-b\",\"actorId\":999}";

    private final TenantFeatureService features = mock(TenantFeatureService.class);
    private final NailOperatorProvider operators = mock(NailOperatorProvider.class);
    private final NailTenantFeatureMapper featureMapper = mock(NailTenantFeatureMapper.class);

    private MockMvc mvc() {
        return MockMvcBuilders.standaloneSetup(new NailOrganizationAdminController(features, operators))
            .setControllerAdvice(new NailExceptionHandler()).build();
    }

    /** 真实服务 + Mock 的 Mapper：用于验证"入参能过、域层拦截"的路径。 */
    private MockMvc mvcWithDomainLayer() {
        return MockMvcBuilders.standaloneSetup(new NailOrganizationAdminController(
                new TenantFeatureService(featureMapper), operators))
            .setControllerAdvice(new NailExceptionHandler()).build();
    }

    @Test
    void listUsesAuthenticatedTenantAndIgnoresClientSuppliedTenant() throws Exception {
        try (MockedStatic<TenantHelper> tenant = mockStatic(TenantHelper.class)) {
            tenant.when(TenantHelper::getTenantId).thenReturn("tenant-a");
            when(features.list("tenant-a")).thenReturn(List.of(row()));

            mvc().perform(get("/nail/organization/features").param("tenantId", "tenant-b"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].featureCode").value(NailConstants.FEATURE_CATALOG))
                .andExpect(jsonPath("$.data[0].enabled").value(true));

            verify(features).list("tenant-a");
            verify(features, never()).list("tenant-b");
        }
    }

    @Test
    void toggleUsesAuthenticatedTenantAndActorAndIgnoresBodyTenant() throws Exception {
        try (MockedStatic<TenantHelper> tenant = mockStatic(TenantHelper.class)) {
            tenant.when(TenantHelper::getTenantId).thenReturn("tenant-a");
            when(operators.currentUserId()).thenReturn(88L);
            when(features.toggle("tenant-a", NailConstants.FEATURE_TOUCH, true, "试点门店", 88L)).thenReturn(row());

            mvc().perform(put("/nail/organization/features/" + NailConstants.FEATURE_TOUCH)
                    .contentType(MediaType.APPLICATION_JSON).content(TOGGLE_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.featureCode").value(NailConstants.FEATURE_CATALOG));

            verify(features).toggle("tenant-a", NailConstants.FEATURE_TOUCH, true, "试点门店", 88L);
            verify(features, never()).toggle("tenant-b", NailConstants.FEATURE_TOUCH, true, "试点门店", 999L);
        }
    }

    @Test
    void toggleWithoutTenantContextIsRejectedBeforeTheDatabase() throws Exception {
        try (MockedStatic<TenantHelper> tenant = mockStatic(TenantHelper.class)) {
            tenant.when(TenantHelper::getTenantId).thenReturn("  ");

            mvcWithDomainLayer().perform(put("/nail/organization/features/" + NailConstants.FEATURE_TOUCH)
                    .contentType(MediaType.APPLICATION_JSON).content(TOGGLE_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(403))
                .andExpect(jsonPath("$.data.errorCode").value("NAIL_TENANT_ACCESS_DENIED"));

            verifyNoInteractions(featureMapper);
        }
    }

    @Test
    void toggleWithoutEnabledFlagIsRejectedBeforeTheDomainLayer() throws Exception {
        try (MockedStatic<TenantHelper> tenant = mockStatic(TenantHelper.class)) {
            tenant.when(TenantHelper::getTenantId).thenReturn("tenant-a");

            mvc().perform(put("/nail/organization/features/" + NailConstants.FEATURE_TOUCH)
                    .contentType(MediaType.APPLICATION_JSON).content("{\"remark\":\"试点门店\"}"))
                .andExpect(status().isBadRequest());

            verifyNoInteractions(features, operators);
        }
    }

    private static NailTenantFeature row() {
        NailTenantFeature feature = new NailTenantFeature();
        feature.setTenantId("tenant-a");
        feature.setFeatureCode(NailConstants.FEATURE_CATALOG);
        feature.setEnabled(true);
        return feature;
    }
}