package org.ruoyi.nail.organization.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.log.annotation.Log;
import org.ruoyi.common.log.enums.BusinessType;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.organization.domain.NailTenantFeature;
import org.ruoyi.nail.organization.service.TenantFeatureService;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 租户功能开关管理端（V067）。菜单与权限见 {@code V067__organization_feature_admin.sql}。
 *
 * <p><b>租户维度只取会话</b>：两个接口都用 {@link TenantHelper#getTenantId()}，入参里没有 tenantId，
 * 请求体里即使带 tenantId 也不会被读取，因此不存在改到别家门店开关的路径；没有租户上下文时
 * 服务层以 {@code NAIL_TENANT_ACCESS_DENIED} 拒绝。
 *
 * <p><b>可维护范围</b>：功能键白名单在 {@link TenantFeatureService#SUPPORTED_FEATURE_CODES}，
 * 与本模块的功能码常量同源；越界键由服务层拒绝，接口不做第二份校验。
 *
 * <p><b>留痕</b>：写操作走 {@code @Log}（操作日志），落库时写 {@code update_by}（首次建档写
 * {@code create_by}），不另建审计表。
 */
@RestController
@RequestMapping("/nail/organization/features")
@RequiredArgsConstructor
public class NailOrganizationAdminController {

    private final TenantFeatureService features;
    private final NailOperatorProvider operators;

    /** 当前租户的功能开关：白名单全量 + 已落库行，未落库的键返回 id 为空的停用占位行。 */
    @GetMapping
    @SaCheckPermission("nail:tenant-feature:list")
    public R<List<NailTenantFeature>> list() {
        return R.ok(features.list(TenantHelper.getTenantId()));
    }

    /** 启用/停用一个功能键；只改 enabled 与备注，不越过生效窗口。 */
    @PutMapping("/{featureCode}")
    @SaCheckPermission("nail:tenant-feature:edit")
    @Log(title = "租户功能开关", businessType = BusinessType.UPDATE)
    public R<NailTenantFeature> toggle(@PathVariable String featureCode, @Valid @RequestBody FeatureBody body) {
        return R.ok(features.toggle(TenantHelper.getTenantId(), featureCode, body.enabled(), body.remark(),
            operators.currentUserId()));
    }

    /** 刻意不接收 tenantId/operatorId：租户与操作人只能来自系统上下文。 */
    public record FeatureBody(@NotNull Boolean enabled, String remark) {
    }
}