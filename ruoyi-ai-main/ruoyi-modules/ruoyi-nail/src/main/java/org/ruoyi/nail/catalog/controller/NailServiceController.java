package org.ruoyi.nail.catalog.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.idempotent.annotation.RepeatSubmit;
import org.ruoyi.common.log.annotation.Log;
import org.ruoyi.common.log.enums.BusinessType;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.catalog.dto.NailServiceQuery;
import org.ruoyi.nail.catalog.dto.NailServiceRequest;
import org.ruoyi.nail.catalog.dto.NailServiceVariantRequest;
import org.ruoyi.nail.catalog.dto.NailServiceVariantVo;
import org.ruoyi.nail.catalog.dto.NailServiceVo;
import org.ruoyi.nail.catalog.service.ServiceCatalogService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/nail/services")
public class NailServiceController {

    private final ServiceCatalogService catalogService;

    @SaCheckPermission("nail:service:list")
    @GetMapping
    public TableDataInfo<NailServiceVo> list(@Valid NailServiceQuery query, PageQuery pageQuery) {
        return catalogService.list(query, pageQuery);
    }

    @SaCheckPermission("nail:service:query")
    @GetMapping("/{serviceId}")
    public R<NailServiceVo> get(@PathVariable Long serviceId) {
        return R.ok(catalogService.get(serviceId));
    }

    @SaCheckPermission("nail:service:create")
    @Log(title = "美甲服务", businessType = BusinessType.INSERT)
    @RepeatSubmit
    @PostMapping
    public R<NailServiceVo> create(@Valid @RequestBody NailServiceRequest request) {
        return R.ok(catalogService.create(request));
    }

    @SaCheckPermission("nail:service:edit")
    @Log(title = "美甲服务", businessType = BusinessType.UPDATE)
    @RepeatSubmit
    @PutMapping("/{serviceId}")
    public R<NailServiceVo> update(@PathVariable Long serviceId,
                                   @Valid @RequestBody NailServiceRequest request) {
        return R.ok(catalogService.update(serviceId, request));
    }

    @SaCheckPermission("nail:service:remove")
    @Log(title = "美甲服务", businessType = BusinessType.DELETE)
    @DeleteMapping("/{serviceIds}")
    public R<Void> delete(@NotEmpty(message = "请选择要删除的服务") @PathVariable Long[] serviceIds) {
        catalogService.delete(List.of(serviceIds));
        return R.ok();
    }

    @SaCheckPermission("nail:service:edit")
    @Log(title = "美甲服务价目", businessType = BusinessType.INSERT)
    @RepeatSubmit
    @PostMapping("/{serviceId}/variants")
    public R<NailServiceVariantVo> createVariant(@PathVariable Long serviceId,
                                                  @Valid @RequestBody NailServiceVariantRequest request) {
        return R.ok(catalogService.createVariant(serviceId, request));
    }

    @SaCheckPermission("nail:service:edit")
    @Log(title = "美甲服务价目", businessType = BusinessType.UPDATE)
    @RepeatSubmit
    @PutMapping("/{serviceId}/variants/{variantId}")
    public R<NailServiceVariantVo> updateVariant(@PathVariable Long serviceId,
                                                  @PathVariable Long variantId,
                                                  @Valid @RequestBody NailServiceVariantRequest request) {
        return R.ok(catalogService.updateVariant(serviceId, variantId, request));
    }

    @SaCheckPermission("nail:service:edit")
    @Log(title = "美甲服务价目", businessType = BusinessType.DELETE)
    @DeleteMapping("/{serviceId}/variants/{variantId}")
    public R<Void> deleteVariant(@PathVariable Long serviceId, @PathVariable Long variantId) {
        catalogService.deleteVariant(serviceId, variantId);
        return R.ok();
    }
}
