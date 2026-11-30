package org.ruoyi.nail.reception.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.log.annotation.Log;
import org.ruoyi.common.log.enums.BusinessType;
import org.ruoyi.nail.reception.dto.ReceptionModeChangeRequest;
import org.ruoyi.nail.reception.dto.ReceptionTenantModeVo;
import org.ruoyi.nail.reception.service.ReceptionTenantModeService;
import org.ruoyi.nail.shared.NailConstants;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/nail/reception-mode")
public class NailReceptionModeController {
    private final ReceptionTenantModeService service;

    @SaCheckPermission("nail:reception-mode:query")
    @GetMapping
    public R<ReceptionTenantModeVo> current() {
        return R.ok(service.current());
    }

    @SaCheckPermission("nail:reception-mode:edit")
    @Log(title = "接待切换仅规则模式", businessType = BusinessType.UPDATE)
    @PostMapping("/rules-only")
    public R<ReceptionTenantModeVo> forceRulesOnly(
        @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
        @Valid @RequestBody ReceptionModeChangeRequest request) {
        return R.ok(service.forceRulesOnly(requestId, request.reason(), request.escalationAssigneeId()));
    }

    @SaCheckPermission("nail:reception-mode:edit")
    @Log(title = "接待恢复模型能力", businessType = BusinessType.UPDATE)
    @PostMapping("/resume-model")
    public R<ReceptionTenantModeVo> resumeModel(
        @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
        @Valid @RequestBody ReceptionModeChangeRequest request) {
        return R.ok(service.resumeModel(requestId, request.reason(), request.escalationAssigneeId()));
    }
}
