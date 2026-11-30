package org.ruoyi.nail.catalog.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.nail.catalog.domain.NailProduct;
import org.ruoyi.nail.catalog.domain.NailProductSku;
import org.ruoyi.nail.catalog.dto.NailProductRequest;
import org.ruoyi.nail.catalog.dto.NailProductQuery;
import org.ruoyi.nail.catalog.dto.NailProductSkuRequest;
import org.ruoyi.nail.catalog.dto.NailProductSkuVo;
import org.ruoyi.nail.catalog.dto.NailProductVo;
import org.ruoyi.nail.catalog.dto.NailStyleAssetVo;
import org.ruoyi.nail.catalog.mapper.NailProductMapper;
import org.ruoyi.nail.catalog.mapper.NailProductSkuMapper;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.springframework.dao.DuplicateKeyException;

import java.util.List;
import java.util.Map;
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
class ProductCatalogServiceTest {

    @Mock
    private NailProductMapper productMapper;
    @Mock
    private NailProductSkuMapper skuMapper;
    @Mock
    private TenantFeatureGuard featureGuard;
    @Mock
    private StyleAssetService styleAssetService;

    private ProductCatalogService service;

    @BeforeAll
    static void initializeMybatisMetadata() {
        initTableInfo(NailProduct.class, "productCatalogServiceTest");
        initTableInfo(NailProductSku.class, "productCatalogSkuTest");
    }

    @BeforeEach
    void setUp() {
        when(featureGuard.requireFeature("nail.catalog")).thenReturn("tenant-a");
        service = new ProductCatalogService(productMapper, skuMapper, featureGuard, styleAssetService);
    }

    @Test
    void createNormalizesCodeAndTypeAndAssignsTenant() {
        doAnswer(invocation -> {
            NailProduct entity = invocation.getArgument(0);
            entity.setId(11L);
            return 1;
        }).when(productMapper).insert(any(NailProduct.class));

        NailProductVo created = service.create(productRequest(" press-01 ", " press_on "));

        ArgumentCaptor<NailProduct> entity = ArgumentCaptor.forClass(NailProduct.class);
        verify(productMapper).insert(entity.capture());
        assertEquals("tenant-a", entity.getValue().getTenantId());
        assertEquals("PRESS-01", entity.getValue().getProductCode());
        assertEquals("PRESS_ON", entity.getValue().getProductType());
        assertEquals("0", entity.getValue().getDelFlag());
        assertEquals(0, entity.getValue().getSort());
        assertEquals(11L, created.getId());
    }

    @Test
    void createUsesOnlyActiveSameTenantCoverAsset() {
        NailProductRequest request = productRequest("PRESS-01", "PRESS_ON");
        request.setCoverAssetId(77L);
        when(styleAssetService.getForTenant("tenant-a", 77L)).thenReturn(NailStyleAssetVo.builder()
            .id(77L).name("法式主图").thumbnailUrl("/media/cover.webp").status("ACTIVE").build());
        doAnswer(invocation -> {
            NailProduct entity = invocation.getArgument(0);
            entity.setId(11L);
            return 1;
        }).when(productMapper).insert(any(NailProduct.class));

        NailProductVo created = service.create(request);

        assertEquals(77L, created.getCoverAssetId());
        assertEquals("法式主图", created.getCoverName());
        assertEquals("/media/cover.webp", created.getCoverThumbnailUrl());
    }

    @Test
    void createRejectsInactiveCoverAsset() {
        NailProductRequest request = productRequest("PRESS-01", "PRESS_ON");
        request.setCoverAssetId(77L);
        when(styleAssetService.getForTenant("tenant-a", 77L)).thenReturn(NailStyleAssetVo.builder()
            .id(77L).status("INACTIVE").build());

        NailBusinessException error = assertThrows(NailBusinessException.class, () -> service.create(request));

        assertEquals(NailErrorCode.PRODUCT_INPUT_INVALID, error.getErrorCode());
        verify(productMapper, never()).insert(any(NailProduct.class));
    }

    @Test
    void listAcceptsMissingOptionalFilters() {
        when(productMapper.selectPage(any(), any())).thenReturn(new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>());

        service.list(new NailProductQuery(), new PageQuery(1, 20));

        verify(productMapper).selectPage(any(), any());
    }

    @Test
    void listReturnsAuthoritativeSkuAggregates() {
        NailProduct product = product(11L);
        product.setSort(5);
        com.baomidou.mybatisplus.extension.plugins.pagination.Page<NailProduct> page =
            new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(1, 20);
        page.setRecords(List.of(product));
        page.setTotal(1);
        NailProductSku active = sku(101L, 11L, 12900, 12, "0");
        NailProductSku inactive = sku(102L, 11L, 18900, 3, "1");
        when(productMapper.selectPage(any(), any())).thenReturn(page);
        when(skuMapper.selectList(any())).thenReturn(List.of(active, inactive));
        when(styleAssetService.getExistingForTenant(eq("tenant-a"), any())).thenReturn(Map.of());

        NailProductVo item = service.list(new NailProductQuery(), new PageQuery(1, 20)).getRows().get(0);

        assertEquals(2, item.getSkuCount());
        assertEquals(1, item.getActiveSkuCount());
        assertEquals(12900, item.getMinPriceCent());
        assertEquals(18900, item.getMaxPriceCent());
        assertEquals(15L, item.getTotalStockQuantity());
    }

    @Test
    void duplicateProductCodeReturnsStableConflictCode() {
        when(productMapper.insert(any(NailProduct.class))).thenThrow(new DuplicateKeyException("duplicate"));

        NailBusinessException error = assertThrows(NailBusinessException.class,
            () -> service.create(productRequest("PRESS-01", "PRESS_ON")));

        assertEquals(NailErrorCode.PRODUCT_CODE_CONFLICT, error.getErrorCode());
    }

    @Test
    void statusUpdateDoesNotOverwriteConcurrentProductFields() {
        NailProduct existing = product(11L);
        existing.setName("并发编辑后的名称");
        when(productMapper.selectOne(any(), eq(false))).thenReturn(existing);
        when(productMapper.updateById(any(NailProduct.class))).thenReturn(1);
        when(skuMapper.selectList(any())).thenReturn(List.of());

        NailProductVo updated = service.updateStatus(11L, "1");

        ArgumentCaptor<NailProduct> patch = ArgumentCaptor.forClass(NailProduct.class);
        verify(productMapper).updateById(patch.capture());
        assertEquals(11L, patch.getValue().getId());
        assertEquals("tenant-a", patch.getValue().getTenantId());
        assertEquals("1", patch.getValue().getStatus());
        assertEquals(null, patch.getValue().getName());
        assertEquals(null, patch.getValue().getProductCode());
        assertEquals(null, patch.getValue().getDescription());
        assertEquals(null, patch.getValue().getSort());
        assertEquals("并发编辑后的名称", updated.getName());
    }

    @Test
    void skuCannotBeCreatedForMissingOrForeignTenantProduct() {
        when(productMapper.selectOne(any(), eq(false))).thenReturn(null);

        NailBusinessException error = assertThrows(NailBusinessException.class,
            () -> service.createSku(88L, skuRequest("SKU-RED")));

        assertEquals(NailErrorCode.PRODUCT_ITEM_NOT_FOUND, error.getErrorCode());
        verify(skuMapper, never()).insert(any(NailProductSku.class));
    }

    @Test
    void skuCodeIsNormalizedAndInventoryIsPreserved() {
        NailProduct parent = product(88L);
        when(productMapper.selectOne(any(), eq(false))).thenReturn(parent);
        doAnswer(invocation -> {
            NailProductSku entity = invocation.getArgument(0);
            entity.setId(99L);
            return 1;
        }).when(skuMapper).insert(any(NailProductSku.class));

        NailProductSkuVo created = service.createSku(88L, skuRequest(" sku-red "));

        ArgumentCaptor<NailProductSku> entity = ArgumentCaptor.forClass(NailProductSku.class);
        verify(skuMapper).insert(entity.capture());
        assertEquals("SKU-RED", entity.getValue().getSkuCode());
        assertEquals(12, created.getStockQuantity());
        assertEquals("tenant-a", entity.getValue().getTenantId());
        assertEquals(88L, entity.getValue().getProductId());
    }

    @Test
    void deleteRejectsPartialCrossTenantSelectionBeforeWriting() {
        when(productMapper.selectList(any())).thenReturn(List.of(product(10L)));

        NailBusinessException error = assertThrows(NailBusinessException.class,
            () -> service.delete(List.of(10L, 20L)));

        assertEquals(NailErrorCode.PRODUCT_ITEM_NOT_FOUND, error.getErrorCode());
        verify(skuMapper, never()).delete(any());
        verify(productMapper, never()).delete(any());
    }

    @Test
    void productLookupContainsTenantAndResourceId() {
        ArgumentCaptor<com.baomidou.mybatisplus.core.conditions.Wrapper<NailProduct>> wrapper =
            ArgumentCaptor.forClass(com.baomidou.mybatisplus.core.conditions.Wrapper.class);
        when(productMapper.selectOne(wrapper.capture(), eq(false))).thenReturn(null);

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
        AtomicReference<Page<NailProduct>> sent = new AtomicReference<>();
        when(productMapper.selectPage(any(), any())).thenAnswer(invocation -> {
            Page<NailProduct> page = invocation.getArgument(0);
            sent.set(page);
            return page;
        });

        service.list(new NailProductQuery(), new PageQuery(null, 1));
        assertEquals(20, sent.get().getSize());

        service.list(new NailProductQuery(), new PageQuery(100, 1));
        assertEquals(100, sent.get().getSize());
    }

    private static NailProduct product(Long id) {
        NailProduct product = new NailProduct();
        product.setId(id);
        product.setTenantId("tenant-a");
        return product;
    }

    private static NailProductSku sku(Long id, Long productId, int priceCent, int stock, String status) {
        NailProductSku sku = new NailProductSku();
        sku.setId(id);
        sku.setProductId(productId);
        sku.setPriceCent(priceCent);
        sku.setStockQuantity(stock);
        sku.setStatus(status);
        return sku;
    }

    private static NailProductRequest productRequest(String code, String type) {
        NailProductRequest request = new NailProductRequest();
        request.setProductCode(code);
        request.setName("法式穿戴甲");
        request.setProductType(type);
        return request;
    }

    private static NailProductSkuRequest skuRequest(String code) {
        NailProductSkuRequest request = new NailProductSkuRequest();
        request.setSkuCode(code);
        request.setName("红色短方");
        request.setPriceCent(12900);
        request.setStockQuantity(12);
        return request;
    }

    private static void initTableInfo(Class<?> type, String namespace) {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), namespace);
        assistant.setCurrentNamespace(namespace);
        TableInfoHelper.initTableInfo(assistant, type);
    }
}
