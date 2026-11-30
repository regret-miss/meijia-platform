package org.ruoyi.nail.organization.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.exception.ServiceException;
import org.ruoyi.nail.organization.domain.NailTenantFeature;
import org.ruoyi.nail.organization.mapper.NailTenantFeatureMapper;
import org.ruoyi.nail.shared.NailConstants;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 租户功能开关（{@code nail_tenant_feature}）。
 *
 * <p><b>读口径</b>：无行、{@code enabled=0}、或当前时间不在 {@code effective_from}/{@code effective_to}
 * 窗口内都视为未开通，见 {@link #isEnabled}。调用方一律传系统上下文的 tenantId，不接受用户输入。
 *
 * <p><b>写入口</b>：只有管理端 {@code /nail/organization/features} 走 {@link #toggle}，
 * 可维护范围由 {@link #SUPPORTED_FEATURE_CODES} 白名单限定；键名本身仍以 {@link NailConstants}
 * 为唯一来源，白名单只声明"哪些键允许在管理端改"，不复制编码值。
 */
@Service
@RequiredArgsConstructor
public class TenantFeatureService {

    /** 管理端可维护的功能键；顺序与 V006 种子行一致，列表接口按此顺序返回。 */
    public static final List<String> SUPPORTED_FEATURE_CODES = List.of(
        NailConstants.FEATURE_CATALOG,
        NailConstants.FEATURE_BOOKING,
        NailConstants.FEATURE_RECEPTION,
        NailConstants.FEATURE_TOUCH,
        NailConstants.FEATURE_CREATION,
        NailConstants.FEATURE_DASHBOARD);

    private static final int MAX_REMARK = 200;

    private final NailTenantFeatureMapper featureMapper;

    public boolean isEnabled(String tenantId, String featureCode) {
        if (tenantId == null || tenantId.isBlank()) {
            return false;
        }
        NailTenantFeature feature = find(tenantId, featureCode);
        if (feature == null || !Boolean.TRUE.equals(feature.getEnabled())) {
            return false;
        }
        Date now = new Date();
        return (feature.getEffectiveFrom() == null || !feature.getEffectiveFrom().after(now))
            && (feature.getEffectiveTo() == null || feature.getEffectiveTo().after(now));
    }

    /**
     * 管理端列表：白名单全量 + 本租户已落库的行。白名单里尚未落库的键返回 {@code id} 为空的占位行
     * （{@code enabled=false}）——新租户没有种子行时页面仍有开关可点，不必手工改库。
     */
    public List<NailTenantFeature> list(String tenantId) {
        String tenant = requireTenantId(tenantId);
        Map<String, NailTenantFeature> stored = new LinkedHashMap<>();
        for (NailTenantFeature feature : featureMapper.selectList(Wrappers.<NailTenantFeature>lambdaQuery()
            .eq(NailTenantFeature::getTenantId, tenant))) {
            stored.put(feature.getFeatureCode(), feature);
        }
        List<NailTenantFeature> merged = new ArrayList<>(SUPPORTED_FEATURE_CODES.size());
        for (String featureCode : SUPPORTED_FEATURE_CODES) {
            NailTenantFeature feature = stored.get(featureCode);
            merged.add(feature == null ? placeholder(tenant, featureCode) : feature);
        }
        return merged;
    }

    /**
     * 启用/停用一个功能键：只改 {@code enabled} 与审计字段，不动生效窗口——打开一个
     * {@code effective_from} 尚未到的开关不会立刻生效，读口径仍由 {@link #isEnabled} 决定。
     *
     * <p>首次维护某键时补建行（新租户没有种子行）；本租户并发首建由唯一键
     * {@code uk_nail_tenant_feature} 兜底，撞键时提示刷新而不是落一条重复开关。
     */
    public NailTenantFeature toggle(String tenantId, String featureCode, Boolean enabled, String remark, Long operatorId) {
        String tenant = requireTenantId(tenantId);
        String supportedCode = requireSupportedFeatureCode(featureCode);
        if (enabled == null) {
            throw new ServiceException("缺少启用状态，无法维护功能开关");
        }
        String note = optionalText(remark);
        NailTenantFeature existing = find(tenant, supportedCode);
        if (existing == null) {
            NailTenantFeature created = new NailTenantFeature();
            created.setId(IdWorker.getId());
            created.setTenantId(tenant);
            created.setFeatureCode(supportedCode);
            created.setEnabled(enabled);
            created.setRemark(note);
            created.setCreateBy(operatorId);
            created.setUpdateBy(operatorId);
            try {
                featureMapper.insert(created);
            } catch (DuplicateKeyException conflict) {
                throw new ServiceException("功能开关正在被并发初始化，请刷新后重试");
            }
        } else {
            NailTenantFeature changed = new NailTenantFeature();
            changed.setId(existing.getId());
            changed.setEnabled(enabled);
            changed.setRemark(note == null ? existing.getRemark() : note);
            changed.setUpdateBy(operatorId);
            featureMapper.updateById(changed);
        }
        return find(tenant, supportedCode);
    }

    private NailTenantFeature find(String tenantId, String featureCode) {
        return featureMapper.selectOne(Wrappers.<NailTenantFeature>lambdaQuery()
            .eq(NailTenantFeature::getTenantId, tenantId)
            .eq(NailTenantFeature::getFeatureCode, featureCode)
            .last("limit 1"), false);
    }

    private static NailTenantFeature placeholder(String tenantId, String featureCode) {
        NailTenantFeature feature = new NailTenantFeature();
        feature.setTenantId(tenantId);
        feature.setFeatureCode(featureCode);
        feature.setEnabled(false);
        return feature;
    }

    /** 租户只能来自系统上下文：缺失即拒绝，避免"没有租户就等于全局"的越权写入。 */
    private static String requireTenantId(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            throw new NailBusinessException(NailErrorCode.TENANT_ACCESS_DENIED, "缺少租户上下文，无法维护功能开关");
        }
        return tenantId;
    }

    /** 不支持的键不落库；提示里只回白名单，不回显请求内容。 */
    private static String requireSupportedFeatureCode(String featureCode) {
        if (featureCode == null || !SUPPORTED_FEATURE_CODES.contains(featureCode)) {
            throw new ServiceException("功能键必须是以下之一：" + String.join("、", SUPPORTED_FEATURE_CODES));
        }
        return featureCode;
    }

    private static String optionalText(String value) {
        if (value == null) {
            return null;
        }
        if (value.length() > MAX_REMARK) {
            throw new ServiceException("备注不超过 " + MAX_REMARK + " 字");
        }
        return value.isBlank() ? null : value;
    }
}