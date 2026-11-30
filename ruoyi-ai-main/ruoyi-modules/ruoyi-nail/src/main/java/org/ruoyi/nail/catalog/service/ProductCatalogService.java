package org.ruoyi.nail.catalog.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.utils.StringUtils;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.catalog.domain.NailProduct;
import org.ruoyi.nail.catalog.domain.NailProductSku;
import org.ruoyi.nail.catalog.dto.NailProductQuery;
import org.ruoyi.nail.catalog.dto.NailProductRequest;
import org.ruoyi.nail.catalog.dto.NailProductSkuRequest;
import org.ruoyi.nail.catalog.dto.NailProductSkuVo;
import org.ruoyi.nail.catalog.dto.NailProductVo;
import org.ruoyi.nail.catalog.dto.NailStyleAssetVo;
import org.ruoyi.nail.catalog.mapper.NailProductMapper;
import org.ruoyi.nail.catalog.mapper.NailProductSkuMapper;
import org.ruoyi.nail.shared.NailConstants;
import org.ruoyi.nail.shared.NailPageQueries;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ProductCatalogService {

    /** 列表缺省页大小兜底：pageSize 缺省时回落 20 条（与前端分页默认一致），避免 PageQuery 默认的"查全部"。 */
    private static final int DEFAULT_PAGE_SIZE = 20;

    private final NailProductMapper productMapper;
    private final NailProductSkuMapper skuMapper;
    private final TenantFeatureGuard featureGuard;
    private final StyleAssetService styleAssetService;

    public TableDataInfo<NailProductVo> list(NailProductQuery query, PageQuery pageQuery) {
        String tenantId = requireCatalog();
        Page<NailProduct> page = productMapper.selectPage(
            NailPageQueries.withDefaultSize(pageQuery, DEFAULT_PAGE_SIZE).build(),
            Wrappers.<NailProduct>lambdaQuery()
                .eq(NailProduct::getTenantId, tenantId)
                .like(StringUtils.isNotBlank(query.getName()), NailProduct::getName, query.getName())
                .eq(StringUtils.isNotBlank(query.getProductType()), NailProduct::getProductType,
                    normalizeType(query.getProductType()))
                .eq(StringUtils.isNotBlank(query.getStatus()), NailProduct::getStatus, query.getStatus())
                .orderByAsc(NailProduct::getSort)
                .orderByDesc(NailProduct::getCreateTime)
                .orderByDesc(NailProduct::getId));
        Map<Long, List<NailProductSku>> skus = skusByProduct(tenantId,
            page.getRecords().stream().map(NailProduct::getId).toList());
        Map<Long, NailStyleAssetVo> covers = styleAssetService.getExistingForTenant(tenantId,
            page.getRecords().stream().map(NailProduct::getCoverAssetId).filter(java.util.Objects::nonNull).toList());
        List<NailProductVo> rows = page.getRecords().stream()
            .map(item -> toVo(item, skus.getOrDefault(item.getId(), List.of()),
                item.getCoverAssetId() == null ? null : covers.get(item.getCoverAssetId())))
            .toList();
        return new TableDataInfo<>(rows, page.getTotal());
    }

    public NailProductVo get(Long productId) {
        String tenantId = requireCatalog();
        return getForTenant(tenantId, productId);
    }

    @Transactional(rollbackFor = Exception.class)
    public NailProductVo create(NailProductRequest request) {
        String tenantId = requireCatalog();
        NailProduct product = new NailProduct();
        apply(product, request, tenantId);
        product.setTenantId(tenantId);
        product.setDelFlag("0");
        try {
            productMapper.insert(product);
        } catch (DuplicateKeyException conflict) {
            throw new NailBusinessException(NailErrorCode.PRODUCT_CODE_CONFLICT);
        }
        return toVo(product, List.of(), coverFor(tenantId, product.getCoverAssetId()));
    }

    @Transactional(rollbackFor = Exception.class)
    public NailProductVo update(Long productId, NailProductRequest request) {
        String tenantId = requireCatalog();
        NailProduct product = requireProduct(tenantId, productId);
        apply(product, request, tenantId);
        try {
            productMapper.updateById(product);
        } catch (DuplicateKeyException conflict) {
            throw new NailBusinessException(NailErrorCode.PRODUCT_CODE_CONFLICT);
        }
        return getForTenant(tenantId, productId);
    }

    @Transactional(rollbackFor = Exception.class)
    public NailProductVo updateStatus(Long productId, String status) {
        String tenantId = requireCatalog();
        requireProduct(tenantId, productId);
        NailProduct patch = new NailProduct();
        patch.setId(productId);
        patch.setTenantId(tenantId);
        patch.setStatus(status);
        if (productMapper.updateById(patch) != 1) {
            throw new NailBusinessException(NailErrorCode.PRODUCT_ITEM_NOT_FOUND);
        }
        return getForTenant(tenantId, productId);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Collection<Long> productIds) {
        String tenantId = requireCatalog();
        if (productIds == null || productIds.isEmpty()) {
            throw new NailBusinessException(NailErrorCode.PRODUCT_INPUT_INVALID, "请选择要删除的商品");
        }
        LinkedHashSet<Long> requestedIds = new LinkedHashSet<>(productIds);
        if (requestedIds.contains(null)) {
            throw new NailBusinessException(NailErrorCode.PRODUCT_INPUT_INVALID, "商品ID不能为空");
        }
        List<Long> ids = productMapper.selectList(Wrappers.<NailProduct>lambdaQuery()
                .select(NailProduct::getId)
                .eq(NailProduct::getTenantId, tenantId)
                .in(NailProduct::getId, requestedIds))
            .stream().map(NailProduct::getId).toList();
        if (ids.size() != requestedIds.size()) {
            throw new NailBusinessException(NailErrorCode.PRODUCT_ITEM_NOT_FOUND);
        }
        skuMapper.delete(Wrappers.<NailProductSku>lambdaQuery()
            .eq(NailProductSku::getTenantId, tenantId)
            .in(NailProductSku::getProductId, ids));
        productMapper.delete(Wrappers.<NailProduct>lambdaQuery()
            .eq(NailProduct::getTenantId, tenantId)
            .in(NailProduct::getId, ids));
    }

    @Transactional(rollbackFor = Exception.class)
    public NailProductSkuVo createSku(Long productId, NailProductSkuRequest request) {
        String tenantId = requireCatalog();
        requireProduct(tenantId, productId);
        NailProductSku sku = new NailProductSku();
        sku.setTenantId(tenantId);
        sku.setProductId(productId);
        sku.setDelFlag("0");
        apply(sku, request);
        try {
            skuMapper.insert(sku);
        } catch (DuplicateKeyException conflict) {
            throw new NailBusinessException(NailErrorCode.SKU_CODE_CONFLICT);
        }
        return toSkuVo(sku);
    }

    @Transactional(rollbackFor = Exception.class)
    public NailProductSkuVo updateSku(Long productId, Long skuId, NailProductSkuRequest request) {
        String tenantId = requireCatalog();
        requireProduct(tenantId, productId);
        NailProductSku sku = requireSku(tenantId, productId, skuId);
        apply(sku, request);
        try {
            skuMapper.updateById(sku);
        } catch (DuplicateKeyException conflict) {
            throw new NailBusinessException(NailErrorCode.SKU_CODE_CONFLICT);
        }
        return toSkuVo(sku);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteSku(Long productId, Long skuId) {
        String tenantId = requireCatalog();
        requireSku(tenantId, productId, skuId);
        skuMapper.delete(Wrappers.<NailProductSku>lambdaQuery()
            .eq(NailProductSku::getTenantId, tenantId)
            .eq(NailProductSku::getProductId, productId)
            .eq(NailProductSku::getId, skuId));
    }

    private NailProductVo getForTenant(String tenantId, Long productId) {
        NailProduct product = requireProduct(tenantId, productId);
        List<NailProductSku> skus = skuMapper.selectList(Wrappers.<NailProductSku>lambdaQuery()
            .eq(NailProductSku::getTenantId, tenantId)
            .eq(NailProductSku::getProductId, productId)
            .orderByAsc(NailProductSku::getCreateTime)
            .orderByAsc(NailProductSku::getId));
        return toVo(product, skus, coverFor(tenantId, product.getCoverAssetId()));
    }

    private Map<Long, List<NailProductSku>> skusByProduct(String tenantId, List<Long> productIds) {
        if (productIds.isEmpty()) {
            return Map.of();
        }
        return skuMapper.selectList(Wrappers.<NailProductSku>lambdaQuery()
                .eq(NailProductSku::getTenantId, tenantId)
                .in(NailProductSku::getProductId, productIds)
                .orderByAsc(NailProductSku::getCreateTime)
                .orderByAsc(NailProductSku::getId))
            .stream().collect(Collectors.groupingBy(NailProductSku::getProductId));
    }

    private NailProduct requireProduct(String tenantId, Long productId) {
        NailProduct product = productMapper.selectOne(Wrappers.<NailProduct>lambdaQuery()
            .eq(NailProduct::getTenantId, tenantId)
            .eq(NailProduct::getId, productId)
            .last("limit 1"), false);
        if (product == null) {
            throw new NailBusinessException(NailErrorCode.PRODUCT_ITEM_NOT_FOUND);
        }
        return product;
    }

    private NailProductSku requireSku(String tenantId, Long productId, Long skuId) {
        NailProductSku sku = skuMapper.selectOne(Wrappers.<NailProductSku>lambdaQuery()
            .eq(NailProductSku::getTenantId, tenantId)
            .eq(NailProductSku::getProductId, productId)
            .eq(NailProductSku::getId, skuId)
            .last("limit 1"), false);
        if (sku == null) {
            throw new NailBusinessException(NailErrorCode.PRODUCT_ITEM_NOT_FOUND, "商品SKU不存在");
        }
        return sku;
    }

    private String requireCatalog() {
        return featureGuard.requireFeature(NailConstants.FEATURE_CATALOG);
    }

    private void apply(NailProduct target, NailProductRequest request, String tenantId) {
        NailStyleAssetVo cover = coverFor(tenantId, request.getCoverAssetId());
        if (cover != null && !"ACTIVE".equals(cover.getStatus())) {
            throw new NailBusinessException(NailErrorCode.PRODUCT_INPUT_INVALID, "商品主图必须选择启用的款式资产");
        }
        target.setProductCode(normalizeCode(request.getProductCode()));
        target.setName(request.getName().trim());
        target.setProductType(normalizeType(request.getProductType()));
        target.setDescription(StringUtils.defaultString(request.getDescription()).trim());
        target.setCoverAssetId(request.getCoverAssetId());
        target.setStatus(request.getStatus());
        target.setSort(request.getSort());
    }

    private static void apply(NailProductSku target, NailProductSkuRequest request) {
        target.setSkuCode(normalizeCode(request.getSkuCode()));
        target.setName(request.getName().trim());
        target.setPriceCent(request.getPriceCent());
        target.setStockQuantity(request.getStockQuantity());
        target.setStatus(request.getStatus());
    }

    private static String normalizeCode(String value) {
        return value.trim().toUpperCase(Locale.ROOT);
    }

    private static String normalizeType(String value) {
        return value == null ? null : value.trim().toUpperCase(Locale.ROOT);
    }

    private NailProductVo toVo(NailProduct product, List<NailProductSku> skus, NailStyleAssetVo cover) {
        List<NailProductSku> sortedSkus = skus.stream().sorted(Comparator
            .comparing(NailProductSku::getCreateTime, Comparator.nullsLast(java.util.Date::compareTo))
            .thenComparing(NailProductSku::getId, Comparator.nullsLast(Long::compareTo))).toList();
        return NailProductVo.builder()
            .id(product.getId()).productCode(product.getProductCode()).name(product.getName())
            .productType(product.getProductType()).description(product.getDescription())
            .coverAssetId(product.getCoverAssetId()).coverName(cover == null ? "" : cover.getName())
            .coverThumbnailUrl(cover == null ? "" : cover.getThumbnailUrl())
            .status(product.getStatus()).sort(product.getSort())
            .skuCount(sortedSkus.size())
            .activeSkuCount((int) sortedSkus.stream().filter(sku -> "0".equals(sku.getStatus())).count())
            .minPriceCent(sortedSkus.stream().map(NailProductSku::getPriceCent).min(Integer::compareTo).orElse(null))
            .maxPriceCent(sortedSkus.stream().map(NailProductSku::getPriceCent).max(Integer::compareTo).orElse(null))
            .totalStockQuantity(sortedSkus.stream().mapToLong(sku -> sku.getStockQuantity()).sum())
            .createTime(product.getCreateTime()).updateTime(product.getUpdateTime())
            .skus(sortedSkus.stream().map(this::toSkuVo).toList())
            .build();
    }

    private NailStyleAssetVo coverFor(String tenantId, Long coverAssetId) {
        return coverAssetId == null ? null : styleAssetService.getForTenant(tenantId, coverAssetId);
    }

    private NailProductSkuVo toSkuVo(NailProductSku sku) {
        return NailProductSkuVo.builder()
            .id(sku.getId()).productId(sku.getProductId()).skuCode(sku.getSkuCode()).name(sku.getName())
            .priceCent(sku.getPriceCent()).stockQuantity(sku.getStockQuantity()).status(sku.getStatus())
            .createTime(sku.getCreateTime()).updateTime(sku.getUpdateTime()).build();
    }
}
