package org.ruoyi.nail.reception.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.log.annotation.Log;
import org.ruoyi.common.log.enums.BusinessType;
import org.ruoyi.nail.reception.dto.CreateReceptionFeedbackRequest;
import org.ruoyi.nail.reception.dto.PromoteRegressionCaseRequest;
import org.ruoyi.nail.reception.dto.ReceptionFeedbackVo;
import org.ruoyi.nail.reception.dto.ReceptionRegressionCaseVo;
import org.ruoyi.nail.reception.dto.ResolveReceptionFeedbackRequest;
import org.ruoyi.nail.reception.service.ReceptionFeedbackService;
import org.ruoyi.nail.shared.NailConstants;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/nail/reception-feedback")
public class NailReceptionFeedbackController {
    private final ReceptionFeedbackService feedbackService;

    @SaCheckPermission("nail:feedback:list")
    @GetMapping("/{feedbackId}")
    public R<ReceptionFeedbackVo> get(@PathVariable Long feedbackId) {
        return R.ok(feedbackService.get(feedbackId));
    }

    @SaCheckPermission("nail:feedback:record")
    @Log(title = "记录接待人工修正", businessType = BusinessType.INSERT)
    @PostMapping("/runs/{runId}")
    public R<ReceptionFeedbackVo> record(@PathVariable Long runId,
                                         @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
                                         @Valid @RequestBody CreateReceptionFeedbackRequest request) {
        return R.ok(feedbackService.record(runId, requestId, request));
    }

    @SaCheckPermission("nail:feedback:review")
    @Log(title = "处理接待反馈", businessType = BusinessType.UPDATE)
    @PostMapping("/{feedbackId}/resolve")
    public R<ReceptionFeedbackVo> resolve(@PathVariable Long feedbackId,
                                          @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
                                          @Valid @RequestBody ResolveReceptionFeedbackRequest request) {
        return R.ok(feedbackService.resolve(feedbackId, requestId, request));
    }

    @SaCheckPermission("nail:regression:manage")
    @Log(title = "接待反馈加入回归集", businessType = BusinessType.INSERT)
    @PostMapping("/{feedbackId}/regression")
    public R<ReceptionRegressionCaseVo> promote(@PathVariable Long feedbackId,
                                                 @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
                                                 @Valid @RequestBody PromoteRegressionCaseRequest request) {
        return R.ok(feedbackService.promote(feedbackId, requestId, request.expectedRoute()));
    }
}
