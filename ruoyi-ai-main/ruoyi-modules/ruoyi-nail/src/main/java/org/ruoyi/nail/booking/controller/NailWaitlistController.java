package org.ruoyi.nail.booking.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.log.annotation.Log;
import org.ruoyi.common.log.enums.BusinessType;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.booking.dto.CreateWaitlistRequest;
import org.ruoyi.nail.booking.dto.WaitlistVo;
import org.ruoyi.nail.booking.service.WaitlistService;
import org.ruoyi.nail.shared.NailConstants;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/nail/waitlist")
public class NailWaitlistController {

    private final WaitlistService waitlistService;

    @SaCheckPermission("nail:waitlist:create")
    @Log(title = "美甲预约候补", businessType = BusinessType.INSERT)
    @PostMapping
    public R<WaitlistVo> create(
        @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
        @Valid @RequestBody CreateWaitlistRequest request) {
        return R.ok(waitlistService.create(requestId, request));
    }

    @SaCheckPermission("nail:waitlist:list")
    @GetMapping
    public TableDataInfo<WaitlistVo> list(PageQuery pageQuery) {
        return waitlistService.list(pageQuery);
    }
}
