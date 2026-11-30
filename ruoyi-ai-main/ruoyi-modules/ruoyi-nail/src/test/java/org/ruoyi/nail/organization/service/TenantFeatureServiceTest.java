package org.ruoyi.nail.organization.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.common.core.exception.ServiceException;
import org.ruoyi.nail.organization.domain.NailTenantFeature;
import org.ruoyi.nail.organization.mapper.NailTenantFeatureMapper;
import org.ruoyi.nail.shared.NailConstants;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;

import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 功能开关的服务层契约：键白名单、租户上下文、写入口径与 {@code isEnabled} 的生效窗口。
 * 租户隔离的取证点有两处：查询条件里必须带 tenant_id，落库行的 tenant_id 只能是调用方传入的租户。
 */
@Tag("dev")
@ExtendWith(MockitoExtension.class)
class TenantFeatureServiceTest {

    private static final String TENANT_COLUMN = "tenant_id";

    @Mock
    private NailTenantFeatureMapper featureMapper;

    private TenantFeatureService service;

    @BeforeAll
    static void initializeMybatisMetadata() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(),
            "organizationTenantFeatureTest");
        assistant.setCurrentNamespace("organizationTenantFeatureTest");
        TableInfoHelper.initTableInfo(assistant, NailTenantFeature.class);
    }

    @BeforeEach
    void setUp() {
        service = new TenantFeatureService(featureMapper);
    }

    @Test
    void unknownFeatureCodeIsRejectedBeforeTouchingTheDatabase() {
        ServiceException error = assertThrows(ServiceException.class,
            () -> service.toggle("tenant-a", "nail.unknown", true, null, 88L));

        assertTrue(error.getMessage().contains(NailConstants.FEATURE_TOUCH));
        verifyNoInteractions(featureMapper);
    }

    @Test
    void missingEnabledFlagOrOverlongRemarkIsRejected() {
        assertThrows(ServiceException.class,
            () -> service.toggle("tenant-a", NailConstants.FEATURE_TOUCH, null, null, 88L));
        assertThrows(ServiceException.class, () -> service.toggle("tenant-a", NailConstants.FEATURE_TOUCH, true,
            "备".repeat(201), 88L));

        verifyNoInteractions(featureMapper);
    }

    @Test
    void missingTenantContextIsRejectedForBothReadAndWrite() {
        NailBusinessException read = assertThrows(NailBusinessException.class, () -> service.list(" "));
        assertEquals(NailErrorCode.TENANT_ACCESS_DENIED, read.getErrorCode());

        NailBusinessException write = assertThrows(NailBusinessException.class,
            () -> service.toggle(null, NailConstants.FEATURE_TOUCH, true, null, 88L));
        assertEquals(NailErrorCode.TENANT_ACCESS_DENIED, write.getErrorCode());

        verifyNoInteractions(featureMapper);
    }

    @Test
    void firstToggleCreatesARowForTheCallingTenantOnly() {
        NailTenantFeature stored = row(NailConstants.FEATURE_TOUCH, true, "试点门店");
        when(featureMapper.selectOne(any(), eq(false))).thenReturn(null, stored);

        NailTenantFeature result = service.toggle("tenant-a", NailConstants.FEATURE_TOUCH, true, "试点门店", 88L);

        assertEquals(stored, result);
        ArgumentCaptor<NailTenantFeature> inserted = ArgumentCaptor.forClass(NailTenantFeature.class);
        verify(featureMapper).insert(inserted.capture());
        NailTenantFeature value = inserted.getValue();
        assertNotNull(value.getId());
        assertEquals("tenant-a", value.getTenantId());
        assertEquals(NailConstants.FEATURE_TOUCH, value.getFeatureCode());
        assertEquals(Boolean.TRUE, value.getEnabled());
        assertEquals("试点门店", value.getRemark());
        assertEquals(88L, value.getCreateBy());
        assertEquals(88L, value.getUpdateBy());
    }

    @Test
    void toggleIsTenantScopedOnBothTheQueryAndTheWrite() {
        when(featureMapper.selectOne(any(), eq(false))).thenReturn(null, row(NailConstants.FEATURE_BOOKING, false, null));

        service.toggle("tenant-a", NailConstants.FEATURE_BOOKING, false, null, 88L);

        ArgumentCaptor<Wrapper<NailTenantFeature>> query = wrapperCaptor();
        verify(featureMapper, times(2)).selectOne(query.capture(), eq(false));
        assertTrue(query.getAllValues().stream().allMatch(captured -> captured.getTargetSql().contains(TENANT_COLUMN)));
        ArgumentCaptor<NailTenantFeature> inserted = ArgumentCaptor.forClass(NailTenantFeature.class);
        verify(featureMapper).insert(inserted.capture());
        assertEquals("tenant-a", inserted.getValue().getTenantId());
    }

    @Test
    void toggleUpdatesExistingRowInPlaceAndKeepsRemarkWhenAbsent() {
        NailTenantFeature existing = row(NailConstants.FEATURE_TOUCH, false, "配置真实发送渠道后灰度启用");
        existing.setId(2061000000000000999L);
        NailTenantFeature after = row(NailConstants.FEATURE_TOUCH, true, "配置真实发送渠道后灰度启用");
        when(featureMapper.selectOne(any(), eq(false))).thenReturn(existing, after);

        NailTenantFeature result = service.toggle("tenant-a", NailConstants.FEATURE_TOUCH, true, "  ", 88L);

        assertEquals(after, result);
        ArgumentCaptor<NailTenantFeature> updated = ArgumentCaptor.forClass(NailTenantFeature.class);
        verify(featureMapper).updateById(updated.capture());
        NailTenantFeature value = updated.getValue();
        assertEquals(existing.getId(), value.getId());
        assertEquals(Boolean.TRUE, value.getEnabled());
        assertEquals("配置真实发送渠道后灰度启用", value.getRemark());
        assertEquals(88L, value.getUpdateBy());
        // tenant_id 不参与 SET：隔离靠查询条件的租户维度与租户插件，不允许被请求改写。
        assertNull(value.getTenantId());
    }

    @Test
    void listMergesWhiteListWithStoredRowsInDeclaredOrder() {
        when(featureMapper.selectList(any())).thenReturn(List.of(row(NailConstants.FEATURE_RECEPTION, true, "已开通")));

        List<NailTenantFeature> rows = service.list("tenant-a");

        assertEquals(TenantFeatureService.SUPPORTED_FEATURE_CODES,
            rows.stream().map(NailTenantFeature::getFeatureCode).toList());
        NailTenantFeature reception = rows.get(2);
        assertEquals(Boolean.TRUE, reception.getEnabled());
        assertNotNull(reception.getId());
        NailTenantFeature catalog = rows.get(0);
        assertNull(catalog.getId());
        assertFalse(catalog.getEnabled());
        assertEquals("tenant-a", catalog.getTenantId());
        ArgumentCaptor<Wrapper<NailTenantFeature>> query = wrapperCaptor();
        verify(featureMapper).selectList(query.capture());
        assertTrue(query.getValue().getTargetSql().contains(TENANT_COLUMN));
    }

    @Test
    void isEnabledRequiresEnabledFlagAndEffectiveWindow() {
        assertFalse(service.isEnabled(null, NailConstants.FEATURE_TOUCH));
        assertFalse(service.isEnabled("tenant-a", NailConstants.FEATURE_TOUCH));

        when(featureMapper.selectOne(any(), eq(false))).thenReturn(
            row(NailConstants.FEATURE_TOUCH, false, null),
            row(NailConstants.FEATURE_TOUCH, true, null),
            feature(true, new Date(System.currentTimeMillis() + 86_400_000L), null),
            feature(true, null, new Date(System.currentTimeMillis() - 86_400_000L)));

        assertFalse(service.isEnabled("tenant-a", NailConstants.FEATURE_TOUCH));
        assertTrue(service.isEnabled("tenant-a", NailConstants.FEATURE_TOUCH));
        assertFalse(service.isEnabled("tenant-a", NailConstants.FEATURE_TOUCH));
        assertFalse(service.isEnabled("tenant-a", NailConstants.FEATURE_TOUCH));
    }

    @SuppressWarnings("unchecked")
    private static ArgumentCaptor<Wrapper<NailTenantFeature>> wrapperCaptor() {
        return ArgumentCaptor.forClass(Wrapper.class);
    }

    private static NailTenantFeature row(String featureCode, boolean enabled, String remark) {
        NailTenantFeature feature = feature(enabled, null, null);
        feature.setId(2061000000000001000L);
        feature.setFeatureCode(featureCode);
        feature.setRemark(remark);
        return feature;
    }

    private static NailTenantFeature feature(boolean enabled, Date effectiveFrom, Date effectiveTo) {
        NailTenantFeature feature = new NailTenantFeature();
        feature.setTenantId("tenant-a");
        feature.setEnabled(enabled);
        feature.setEffectiveFrom(effectiveFrom);
        feature.setEffectiveTo(effectiveTo);
        return feature;
    }
}