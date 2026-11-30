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
import org.ruoyi.nail.catalog.dto.NailProductQuery;
import org.ruoyi.nail.catalog.dto.NailProductRequest;
import org.ruoyi.nail.catalog.dto.NailProductStatusRequest;
import org.ruoyi.nail.catalog.dto.NailProductSkuRequest;
import org.ruoyi.nail.catalog.dto.NailProductSkuVo;
import org.ruoyi.nail.catalog.dto.NailProductVo;
import org.ruoyi.nail.catalog.service.ProductCatalogService;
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
@RequestMapping("/nail/products")
public class NailProductController {

    private final ProductCatalogService catalogService;

    @SaCheckPermission("nail:product:list")
    @GetMapping
    public TableDataInfo<NailProductVo> list(@Valid NailProductQuery query, PageQuery pageQuery) {
        return catalogService.list(query, pageQuery);
    }

    @SaCheckPermission("nail:product:query")
    @GetMapping("/{productId}")
    public R<NailProductVo> get(@PathVariable Long productId) {
        return R.ok(catalogService.get(productId));
    }

    @SaCheckPermission("nail:product:create")
    @Log(title = "美甲商品", businessType = BusinessType.INSERT)
    @RepeatSubmit
    @PostMapping
    public R<NailProductVo> create(@Valid @RequestBody NailProductRequest request) {
        return R.ok(catalogService.create(request));
    }

    @SaCheckPermission("nail:product:edit")
    @Log(title = "美甲商品", businessType = BusinessType.UPDATE)
    @RepeatSubmit
    @PutMapping("/{productId}")
    public R<NailProductVo> update(@PathVariable Long productId,
                                   @Valid @RequestBody NailProductRequest request) {
        return R.ok(catalogService.update(productId, request));
    }

    @SaCheckPermission("nail:product:edit")
    @Log(title = "美甲商品状态", businessType = BusinessType.UPDATE)
    @RepeatSubmit
    @PutMapping("/{productId}/status")
    public R<NailProductVo> updateStatus(@PathVariable Long productId,
                                         @Valid @RequestBody NailProductStatusRequest request) {
        return R.ok(catalogService.updateStatus(productId, request.getStatus()));
    }

    @SaCheckPermission("nail:product:remove")
    @Log(title = "美甲商品", businessType = BusinessType.DELETE)
    @DeleteMapping("/{productIds}")
    public R<Void> delete(@NotEmpty(message = "请选择要删除的商品") @PathVariable Long[] productIds) {
        catalogService.delete(List.of(productIds));
        return R.ok();
    }

    @SaCheckPermission("nail:product:edit")
    @Log(title = "商品SKU", businessType = BusinessType.INSERT)
    @RepeatSubmit
    @PostMapping("/{productId}/skus")
    public R<NailProductSkuVo> createSku(@PathVariable Long productId,
                                         @Valid @RequestBody NailProductSkuRequest request) {
        return R.ok(catalogService.createSku(productId, request));
    }

    @SaCheckPermission("nail:product:edit")
    @Log(title = "商品SKU", businessType = BusinessType.UPDATE)
    @RepeatSubmit
    @PutMapping("/{productId}/skus/{skuId}")
    public R<NailProductSkuVo> updateSku(@PathVariable Long productId, @PathVariable Long skuId,
                                         @Valid @RequestBody NailProductSkuRequest request) {
        return R.ok(catalogService.updateSku(productId, skuId, request));
    }

    @SaCheckPermission("nail:product:edit")
    @Log(title = "商品SKU", businessType = BusinessType.DELETE)
    @DeleteMapping("/{productId}/skus/{skuId}")
    public R<Void> deleteSku(@PathVariable Long productId, @PathVariable Long skuId) {
        catalogService.deleteSku(productId, skuId);
        return R.ok();
    }
}
