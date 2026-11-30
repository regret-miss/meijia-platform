package org.ruoyi.nail.catalog.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.idempotent.annotation.RepeatSubmit;
import org.ruoyi.common.log.annotation.Log;
import org.ruoyi.common.log.enums.BusinessType;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.catalog.dto.NailStyleAssetMetadataRequest;
import org.ruoyi.nail.catalog.dto.NailStyleAssetQuery;
import org.ruoyi.nail.catalog.dto.NailStyleAssetUploadRequest;
import org.ruoyi.nail.catalog.dto.NailStyleAssetVo;
import org.ruoyi.nail.catalog.service.StyleAssetService;
import org.ruoyi.nail.shared.NailConstants;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/nail/style-assets")
public class NailStyleAssetController {

    private final StyleAssetService styleAssetService;

    @SaCheckPermission("nail:style-asset:list")
    @GetMapping
    public TableDataInfo<NailStyleAssetVo> list(@Valid NailStyleAssetQuery query, PageQuery pageQuery) {
        return styleAssetService.list(query, pageQuery);
    }

    @SaCheckPermission("nail:style-asset:query")
    @GetMapping("/{assetId}")
    public R<NailStyleAssetVo> get(@PathVariable Long assetId) {
        return R.ok(styleAssetService.get(assetId));
    }

    @SaCheckPermission("nail:style-asset:create")
    @Log(title = "美甲款式资产", businessType = BusinessType.INSERT)
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public R<NailStyleAssetVo> upload(
        @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
        @Valid @ModelAttribute NailStyleAssetUploadRequest request) {
        return R.ok(styleAssetService.upload(requestId, request));
    }

    @SaCheckPermission("nail:style-asset:edit")
    @Log(title = "美甲款式资产", businessType = BusinessType.UPDATE)
    @RepeatSubmit
    @PutMapping("/{assetId}")
    public R<NailStyleAssetVo> update(
        @PathVariable Long assetId,
        @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
        @Valid @RequestBody NailStyleAssetMetadataRequest request) {
        return R.ok(styleAssetService.update(assetId, requestId, request));
    }

    @SaCheckPermission("nail:style-asset:remove")
    @Log(title = "美甲款式资产", businessType = BusinessType.DELETE)
    @DeleteMapping("/{assetId}")
    public R<Void> delete(@PathVariable Long assetId,
                          @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId) {
        styleAssetService.delete(assetId, requestId);
        return R.ok();
    }
}
