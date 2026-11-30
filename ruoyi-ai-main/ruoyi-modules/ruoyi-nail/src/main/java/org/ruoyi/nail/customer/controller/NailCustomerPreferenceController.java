package org.ruoyi.nail.customer.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.log.annotation.Log;
import org.ruoyi.common.log.enums.BusinessType;
import org.ruoyi.nail.customer.dto.CreateCustomerPreferenceRequest;
import org.ruoyi.nail.customer.dto.CustomerPreferenceVo;
import org.ruoyi.nail.customer.dto.RevokeCustomerPreferenceRequest;
import org.ruoyi.nail.customer.service.CustomerPreferenceService;
import org.ruoyi.nail.shared.NailConstants;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/nail/customers/{customerId}/preferences")
public class NailCustomerPreferenceController {
    private final CustomerPreferenceService preferenceService;

    @SaCheckPermission("nail:customer:preference:list")
    @GetMapping
    public R<List<CustomerPreferenceVo>> list(@PathVariable Long customerId) {
        return R.ok(preferenceService.list(customerId));
    }

    @SaCheckPermission("nail:customer:preference:manage")
    @Log(title = "客户偏好确认", businessType = BusinessType.INSERT)
    @PostMapping
    public R<CustomerPreferenceVo> create(
        @PathVariable Long customerId,
        @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
        @Valid @RequestBody CreateCustomerPreferenceRequest request) {
        return R.ok(preferenceService.create(customerId, requestId, request));
    }

    @SaCheckPermission("nail:customer:preference:manage")
    @Log(title = "客户偏好撤销", businessType = BusinessType.UPDATE)
    @PostMapping("/{preferenceId}/revoke")
    public R<CustomerPreferenceVo> revoke(
        @PathVariable Long customerId,
        @PathVariable Long preferenceId,
        @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
        @Valid @RequestBody RevokeCustomerPreferenceRequest request) {
        return R.ok(preferenceService.revoke(customerId, preferenceId, requestId, request));
    }
}
