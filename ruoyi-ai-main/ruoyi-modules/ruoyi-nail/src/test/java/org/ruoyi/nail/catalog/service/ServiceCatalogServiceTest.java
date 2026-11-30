package org.ruoyi.nail.catalog.service;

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
import org.ruoyi.nail.catalog.domain.NailService;
import org.ruoyi.nail.catalog.domain.NailServiceVariant;
import org.ruoyi.nail.catalog.dto.NailServiceQuery;
import org.ruoyi.nail.catalog.dto.NailServiceRequest;
import org.ruoyi.nail.catalog.dto.NailServiceVariantRequest;
import org.ruoyi.nail.catalog.dto.NailServiceVariantVo;
import org.ruoyi.nail.catalog.dto.NailServiceVo;
import org.ruoyi.nail.catalog.mapper.NailServiceMapper;
import org.ruoyi.nail.catalog.mapper.NailServiceVariantMapper;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;
import org.springframework.dao.DuplicateKeyException;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class ServiceCatalogServiceTest {

    @Mock
    private NailServiceMapper serviceMapper;
    @Mock
    private NailServiceVariantMapper variantMapper;
    @Mock
    private TenantFeatureGuard featureGuard;

    private ServiceCatalogService service;

    @BeforeAll
    static void initializeMybatisMetadata() {
        initTableInfo(NailService.class, "serviceCatalogServiceTest");
        initTableInfo(NailServiceVariant.class, "serviceCatalogVariantTest");
    }

    @BeforeEach
    void setUp() {
        when(featureGuard.requireFeature("nail.catalog")).thenReturn("tenant-a");
        service = new ServiceCatalogService(serviceMapper, variantMapper, featureGuard, new ObjectMapper());
    }

    @Test
    void createNormalizesCodeAndAssignsCurrentTenant() {
        doAnswer(invocation -> {
            NailService entity = invocation.getArgument(0);
            entity.setId(11L);
            return 1;
        }).when(serviceMapper).insert(any(NailService.class));

        NailServiceVo created = service.create(serviceRequest(" spa_basic "));

        ArgumentCaptor<NailService> entity = ArgumentCaptor.forClass(NailService.class);
        verify(serviceMapper).insert(entity.capture());
        assertEquals("tenant-a", entity.getValue().getTenantId());
        assertEquals("SPA_BASIC", entity.getValue().getServiceCode());
        assertEquals("0", entity.getValue().getDelFlag());
        assertEquals(11L, created.getId());
    }

    @Test
    void duplicateServiceCodeReturnsStableConflictCode() {
        when(serviceMapper.insert(any(NailService.class))).thenThrow(new DuplicateKeyException("duplicate"));

        NailBusinessException error = assertThrows(NailBusinessException.class,
            () -> service.create(serviceRequest("SPA_BASIC")));

        assertEquals(NailErrorCode.CATALOG_CODE_CONFLICT, error.getErrorCode());
    }

    @Test
    void variantCannotBeCreatedUnderMissingOrForeignTenantService() {
        when(serviceMapper.selectOne(any(), eq(false))).thenReturn(null);

        NailBusinessException error = assertThrows(NailBusinessException.class,
            () -> service.createVariant(88L, variantRequest()));

        assertEquals(NailErrorCode.CATALOG_ITEM_NOT_FOUND, error.getErrorCode());
        verify(variantMapper, never()).insert(any(NailServiceVariant.class));
    }

    @Test
    void variantTechniciansAreDeduplicatedAndSorted() {
        NailService parent = new NailService();
        parent.setId(88L);
        parent.setTenantId("tenant-a");
        when(serviceMapper.selectOne(any(), eq(false))).thenReturn(parent);
        doAnswer(invocation -> {
            NailServiceVariant entity = invocation.getArgument(0);
            entity.setId(99L);
            return 1;
        }).when(variantMapper).insert(any(NailServiceVariant.class));
        NailServiceVariantRequest request = variantRequest();
        request.setTechnicianIds(List.of(9L, 3L, 9L));

        NailServiceVariantVo created = service.createVariant(88L, request);

        ArgumentCaptor<NailServiceVariant> entity = ArgumentCaptor.forClass(NailServiceVariant.class);
        verify(variantMapper).insert(entity.capture());
        assertEquals("[3,9]", entity.getValue().getTechnicianIdsJson());
        assertEquals(List.of(3L, 9L), created.getTechnicianIds());
        assertEquals("tenant-a", entity.getValue().getTenantId());
    }

    @Test
    void lookupWrapperContainsTenantAndResourceId() {
        ArgumentCaptor<com.baomidou.mybatisplus.core.conditions.Wrapper<NailService>> wrapper =
            ArgumentCaptor.forClass(com.baomidou.mybatisplus.core.conditions.Wrapper.class);
        when(serviceMapper.selectOne(wrapper.capture(), eq(false))).thenReturn(null);

        assertThrows(NailBusinessException.class, () -> service.get(42L));

        com.baomidou.mybatisplus.core.conditions.AbstractWrapper<?, ?, ?> query =
            (com.baomidou.mybatisplus.core.conditions.AbstractWrapper<?, ?, ?>) wrapper.getValue();
        query.getSqlSegment();
        assertTrue(query.getParamNameValuePairs().containsValue("tenant-a"));
        assertTrue(query.getParamNameValuePairs().containsValue(42L));
    }

    /** 缺省 pageSize 时回落 20 条，避免 PageQuery 默认的"查全部"；显式 pageSize 原样透传。 */
    @Test
    void listFallsBackToDefaultPageSizeWhenOmittedAndKeepsExplicitSize() {
        AtomicReference<Page<NailService>> sent = new AtomicReference<>();
        when(serviceMapper.selectPage(any(), any())).thenAnswer(invocation -> {
            Page<NailService> page = invocation.getArgument(0);
            sent.set(page);
            return page;
        });

        service.list(new NailServiceQuery(), new PageQuery(null, 1));
        assertEquals(20, sent.get().getSize());

        service.list(new NailServiceQuery(), new PageQuery(100, 1));
        assertEquals(100, sent.get().getSize());
    }

    private static NailServiceRequest serviceRequest(String code) {
        NailServiceRequest request = new NailServiceRequest();
        request.setServiceCode(code);
        request.setName("基础护理");
        return request;
    }

    private static NailServiceVariantRequest variantRequest() {
        NailServiceVariantRequest request = new NailServiceVariantRequest();
        request.setName("标准款");
        request.setPriceCent(19900);
        request.setDurationMinute(90);
        return request;
    }

    private static void initTableInfo(Class<?> type, String namespace) {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), namespace);
        assistant.setCurrentNamespace(namespace);
        TableInfoHelper.initTableInfo(assistant, type);
    }
}
