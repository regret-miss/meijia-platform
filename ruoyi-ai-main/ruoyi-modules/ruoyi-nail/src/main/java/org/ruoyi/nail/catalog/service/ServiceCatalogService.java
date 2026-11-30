package org.ruoyi.nail.catalog.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.utils.StringUtils;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.catalog.domain.NailService;
import org.ruoyi.nail.catalog.domain.NailServiceVariant;
import org.ruoyi.nail.catalog.dto.NailServiceQuery;
import org.ruoyi.nail.catalog.dto.NailServiceRequest;
import org.ruoyi.nail.catalog.dto.NailServiceVariantRequest;
import org.ruoyi.nail.catalog.dto.NailServiceVariantVo;
import org.ruoyi.nail.catalog.dto.NailServiceVo;
import org.ruoyi.nail.catalog.mapper.NailServiceMapper;
import org.ruoyi.nail.catalog.mapper.NailServiceVariantMapper;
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
public class ServiceCatalogService {

    /** 列表缺省页大小兜底：pageSize 缺省时回落 20 条（与前端分页默认一致），避免 PageQuery 默认的"查全部"。 */
    private static final int DEFAULT_PAGE_SIZE = 20;

    private final NailServiceMapper serviceMapper;
    private final NailServiceVariantMapper variantMapper;
    private final TenantFeatureGuard featureGuard;
    private final ObjectMapper objectMapper;

    public TableDataInfo<NailServiceVo> list(NailServiceQuery query, PageQuery pageQuery) {
        String tenantId = requireCatalog();
        Page<NailService> page = serviceMapper.selectPage(
            NailPageQueries.withDefaultSize(pageQuery, DEFAULT_PAGE_SIZE).build(),
            Wrappers.<NailService>lambdaQuery()
                .eq(NailService::getTenantId, tenantId)
                .like(StringUtils.isNotBlank(query.getName()), NailService::getName, query.getName())
                .eq(StringUtils.isNotBlank(query.getStatus()), NailService::getStatus, query.getStatus())
                .orderByAsc(NailService::getSort)
                .orderByDesc(NailService::getCreateTime));
        Map<Long, List<NailServiceVariant>> variants = variantsByService(tenantId,
            page.getRecords().stream().map(NailService::getId).toList());
        List<NailServiceVo> rows = page.getRecords().stream()
            .map(item -> toVo(item, variants.getOrDefault(item.getId(), List.of())))
            .toList();
        return new TableDataInfo<>(rows, page.getTotal());
    }

    public NailServiceVo get(Long serviceId) {
        String tenantId = requireCatalog();
        NailService service = requireService(tenantId, serviceId);
        return toVo(service, variantMapper.selectList(Wrappers.<NailServiceVariant>lambdaQuery()
            .eq(NailServiceVariant::getTenantId, tenantId)
            .eq(NailServiceVariant::getServiceId, serviceId)
            .orderByAsc(NailServiceVariant::getSort)));
    }

    @Transactional(rollbackFor = Exception.class)
    public NailServiceVo create(NailServiceRequest request) {
        String tenantId = requireCatalog();
        NailService service = new NailService();
        apply(service, request);
        service.setTenantId(tenantId);
        service.setDelFlag("0");
        try {
            serviceMapper.insert(service);
        } catch (DuplicateKeyException conflict) {
            throw new NailBusinessException(NailErrorCode.CATALOG_CODE_CONFLICT);
        }
        return toVo(service, List.of());
    }

    @Transactional(rollbackFor = Exception.class)
    public NailServiceVo update(Long serviceId, NailServiceRequest request) {
        String tenantId = requireCatalog();
        NailService service = requireService(tenantId, serviceId);
        apply(service, request);
        try {
            serviceMapper.updateById(service);
        } catch (DuplicateKeyException conflict) {
            throw new NailBusinessException(NailErrorCode.CATALOG_CODE_CONFLICT);
        }
        return getForTenant(tenantId, serviceId);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Collection<Long> serviceIds) {
        String tenantId = requireCatalog();
        if (serviceIds == null || serviceIds.isEmpty()) {
            throw new NailBusinessException(NailErrorCode.CATALOG_INPUT_INVALID, "请选择要删除的服务");
        }
        List<Long> ids = serviceMapper.selectList(Wrappers.<NailService>lambdaQuery()
                .select(NailService::getId)
                .eq(NailService::getTenantId, tenantId)
                .in(NailService::getId, serviceIds))
            .stream().map(NailService::getId).toList();
        if (ids.size() != new LinkedHashSet<>(serviceIds).size()) {
            throw new NailBusinessException(NailErrorCode.CATALOG_ITEM_NOT_FOUND);
        }
        variantMapper.delete(Wrappers.<NailServiceVariant>lambdaQuery()
            .eq(NailServiceVariant::getTenantId, tenantId)
            .in(NailServiceVariant::getServiceId, ids));
        serviceMapper.delete(Wrappers.<NailService>lambdaQuery()
            .eq(NailService::getTenantId, tenantId)
            .in(NailService::getId, ids));
    }

    @Transactional(rollbackFor = Exception.class)
    public NailServiceVariantVo createVariant(Long serviceId, NailServiceVariantRequest request) {
        String tenantId = requireCatalog();
        requireService(tenantId, serviceId);
        NailServiceVariant variant = new NailServiceVariant();
        variant.setTenantId(tenantId);
        variant.setServiceId(serviceId);
        variant.setDelFlag("0");
        apply(variant, request);
        variantMapper.insert(variant);
        return toVariantVo(variant);
    }

    @Transactional(rollbackFor = Exception.class)
    public NailServiceVariantVo updateVariant(Long serviceId, Long variantId,
                                               NailServiceVariantRequest request) {
        String tenantId = requireCatalog();
        requireService(tenantId, serviceId);
        NailServiceVariant variant = requireVariant(tenantId, serviceId, variantId);
        apply(variant, request);
        variantMapper.updateById(variant);
        return toVariantVo(variant);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteVariant(Long serviceId, Long variantId) {
        String tenantId = requireCatalog();
        requireVariant(tenantId, serviceId, variantId);
        variantMapper.delete(Wrappers.<NailServiceVariant>lambdaQuery()
            .eq(NailServiceVariant::getTenantId, tenantId)
            .eq(NailServiceVariant::getServiceId, serviceId)
            .eq(NailServiceVariant::getId, variantId));
    }

    private NailServiceVo getForTenant(String tenantId, Long serviceId) {
        NailService service = requireService(tenantId, serviceId);
        List<NailServiceVariant> variants = variantMapper.selectList(Wrappers.<NailServiceVariant>lambdaQuery()
            .eq(NailServiceVariant::getTenantId, tenantId)
            .eq(NailServiceVariant::getServiceId, serviceId)
            .orderByAsc(NailServiceVariant::getSort));
        return toVo(service, variants);
    }

    private Map<Long, List<NailServiceVariant>> variantsByService(String tenantId, List<Long> serviceIds) {
        if (serviceIds.isEmpty()) {
            return Map.of();
        }
        return variantMapper.selectList(Wrappers.<NailServiceVariant>lambdaQuery()
                .eq(NailServiceVariant::getTenantId, tenantId)
                .in(NailServiceVariant::getServiceId, serviceIds)
                .orderByAsc(NailServiceVariant::getSort))
            .stream().collect(Collectors.groupingBy(NailServiceVariant::getServiceId));
    }

    private NailService requireService(String tenantId, Long serviceId) {
        NailService service = serviceMapper.selectOne(Wrappers.<NailService>lambdaQuery()
            .eq(NailService::getTenantId, tenantId)
            .eq(NailService::getId, serviceId)
            .last("limit 1"), false);
        if (service == null) {
            throw new NailBusinessException(NailErrorCode.CATALOG_ITEM_NOT_FOUND);
        }
        return service;
    }

    private NailServiceVariant requireVariant(String tenantId, Long serviceId, Long variantId) {
        NailServiceVariant variant = variantMapper.selectOne(Wrappers.<NailServiceVariant>lambdaQuery()
            .eq(NailServiceVariant::getTenantId, tenantId)
            .eq(NailServiceVariant::getServiceId, serviceId)
            .eq(NailServiceVariant::getId, variantId)
            .last("limit 1"), false);
        if (variant == null) {
            throw new NailBusinessException(NailErrorCode.CATALOG_ITEM_NOT_FOUND);
        }
        return variant;
    }

    private String requireCatalog() {
        return featureGuard.requireFeature(NailConstants.FEATURE_CATALOG);
    }

    private static void apply(NailService target, NailServiceRequest request) {
        target.setServiceCode(request.getServiceCode().trim().toUpperCase(Locale.ROOT));
        target.setName(request.getName().trim());
        target.setDescription(StringUtils.defaultString(request.getDescription()).trim());
        target.setStatus(request.getStatus());
        target.setSort(request.getSort());
    }

    private void apply(NailServiceVariant target, NailServiceVariantRequest request) {
        List<Long> technicianIds = request.getTechnicianIds() == null ? List.of()
            : request.getTechnicianIds().stream().filter(java.util.Objects::nonNull).distinct().sorted().toList();
        target.setName(request.getName().trim());
        target.setPriceCent(request.getPriceCent());
        target.setDurationMinute(request.getDurationMinute());
        target.setTechnicianIdsJson(writeTechnicianIds(technicianIds));
        target.setStatus(request.getStatus());
        target.setSort(request.getSort());
    }

    private NailServiceVo toVo(NailService service, List<NailServiceVariant> variants) {
        return NailServiceVo.builder()
            .id(service.getId()).serviceCode(service.getServiceCode()).name(service.getName())
            .description(service.getDescription()).status(service.getStatus()).sort(service.getSort())
            .createTime(service.getCreateTime()).updateTime(service.getUpdateTime())
            .variants(variants.stream().sorted(Comparator
                .comparing(NailServiceVariant::getSort, Comparator.nullsLast(Integer::compareTo))
                .thenComparing(NailServiceVariant::getId, Comparator.nullsLast(Long::compareTo)))
                .map(this::toVariantVo).toList())
            .build();
    }

    private NailServiceVariantVo toVariantVo(NailServiceVariant variant) {
        return NailServiceVariantVo.builder()
            .id(variant.getId()).serviceId(variant.getServiceId()).name(variant.getName())
            .priceCent(variant.getPriceCent()).durationMinute(variant.getDurationMinute())
            .technicianIds(readTechnicianIds(variant.getTechnicianIdsJson()))
            .status(variant.getStatus()).sort(variant.getSort())
            .createTime(variant.getCreateTime()).updateTime(variant.getUpdateTime()).build();
    }

    private String writeTechnicianIds(List<Long> ids) {
        try {
            return objectMapper.writeValueAsString(ids);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Unable to serialize technician IDs", exception);
        }
    }

    private List<Long> readTechnicianIds(String json) {
        if (StringUtils.isBlank(json)) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() { });
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Invalid technician IDs stored in catalog", exception);
        }
    }
}
