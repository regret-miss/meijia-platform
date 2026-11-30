package org.ruoyi.nail.creation.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.log.annotation.Log;
import org.ruoyi.common.log.enums.BusinessType;
import org.ruoyi.nail.catalog.dto.NailStyleAssetVo;
import org.ruoyi.nail.creation.dto.AdoptCreationResultRequest;
import org.ruoyi.nail.creation.dto.CreationResultVo;
import org.ruoyi.nail.creation.dto.RejectCreationResultRequest;
import org.ruoyi.nail.creation.service.CreationResultReviewService;
import org.ruoyi.nail.shared.NailConstants;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/nail/creation/results")
public class NailCreationResultController {
    private final CreationResultReviewService reviewService;

    @SaCheckPermission("nail:creation:review")
    @Log(title = "拒绝AI美甲创作结果", businessType = BusinessType.UPDATE)
    @PostMapping("/{resultId}/reject")
    public R<CreationResultVo> reject(@PathVariable Long resultId,
                                     @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
                                     @Valid @RequestBody RejectCreationResultRequest request) {
        return R.ok(reviewService.reject(resultId, requestId, request.getReason()));
    }

    @SaCheckPermission("nail:creation:adopt")
    @Log(title = "采纳AI美甲创作结果", businessType = BusinessType.INSERT)
    @PostMapping("/{resultId}/adopt")
    public R<NailStyleAssetVo> adopt(@PathVariable Long resultId,
                                    @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
                                    @Valid @RequestBody AdoptCreationResultRequest request) {
        return R.ok(reviewService.adopt(resultId, requestId, request));
    }
}

