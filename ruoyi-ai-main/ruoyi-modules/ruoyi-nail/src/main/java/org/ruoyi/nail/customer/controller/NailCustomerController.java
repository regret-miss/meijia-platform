package org.ruoyi.nail.customer.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.log.annotation.Log;
import org.ruoyi.common.log.enums.BusinessType;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.customer.dto.CreateManualCustomerRequest;
import org.ruoyi.nail.customer.dto.CustomerQuery;
import org.ruoyi.nail.customer.dto.CustomerVo;
import org.ruoyi.nail.customer.service.CustomerProfileService;
import org.ruoyi.nail.shared.NailConstants;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/nail/customers")
public class NailCustomerController {

    private final CustomerProfileService customerService;

    @SaCheckPermission("nail:customer:list")
    @GetMapping
    public TableDataInfo<CustomerVo> list(@Valid CustomerQuery query, PageQuery pageQuery) {
        return customerService.list(query, pageQuery);
    }

    @SaCheckPermission("nail:customer:query")
    @GetMapping("/{customerId}")
    public R<CustomerVo> get(@PathVariable Long customerId) {
        return R.ok(customerService.get(customerId));
    }

    @SaCheckPermission("nail:customer:create")
    @Log(title = "人工客户建档", businessType = BusinessType.INSERT)
    @PostMapping("/manual")
    public R<CustomerVo> createManual(
        @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
        @Valid @RequestBody CreateManualCustomerRequest request) {
        return R.ok(customerService.createManual(requestId, request));
    }
}
