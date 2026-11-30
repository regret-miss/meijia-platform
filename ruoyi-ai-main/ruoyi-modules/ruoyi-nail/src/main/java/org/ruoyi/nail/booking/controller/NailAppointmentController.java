package org.ruoyi.nail.booking.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.log.annotation.Log;
import org.ruoyi.common.log.enums.BusinessType;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.booking.dto.AppointmentQuery;
import org.ruoyi.nail.booking.dto.AppointmentVo;
import org.ruoyi.nail.booking.dto.CancelAppointmentRequest;
import org.ruoyi.nail.booking.dto.CheckinAppointmentRequest;
import org.ruoyi.nail.booking.dto.CreateAppointmentRequest;
import org.ruoyi.nail.booking.service.AppointmentService;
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
@RequestMapping("/nail/appointments")
public class NailAppointmentController {

    private final AppointmentService appointmentService;

    @SaCheckPermission("nail:appointment:list")
    @GetMapping
    public TableDataInfo<AppointmentVo> list(@Valid AppointmentQuery query, PageQuery pageQuery) {
        return appointmentService.list(query, pageQuery);
    }

    @SaCheckPermission("nail:appointment:query")
    @GetMapping("/{appointmentId}")
    public R<AppointmentVo> get(@PathVariable Long appointmentId) {
        return R.ok(appointmentService.get(appointmentId));
    }

    @SaCheckPermission("nail:appointment:create")
    @Log(title = "美甲预约", businessType = BusinessType.INSERT)
    @PostMapping
    public R<AppointmentVo> create(
        @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
        @Valid @RequestBody CreateAppointmentRequest request) {
        return R.ok(appointmentService.create(requestId, request));
    }

    @SaCheckPermission("nail:appointment:confirm")
    @Log(title = "确认美甲预约", businessType = BusinessType.UPDATE)
    @PostMapping("/{appointmentId}/confirm")
    public R<AppointmentVo> confirm(
        @PathVariable Long appointmentId,
        @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId) {
        return R.ok(appointmentService.confirm(appointmentId, requestId));
    }

    @SaCheckPermission("nail:appointment:cancel")
    @Log(title = "取消美甲预约", businessType = BusinessType.UPDATE)
    @PostMapping("/{appointmentId}/cancel")
    public R<AppointmentVo> cancel(
        @PathVariable Long appointmentId,
        @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
        @Valid @RequestBody CancelAppointmentRequest request) {
        return R.ok(appointmentService.cancel(appointmentId, requestId, request));
    }

    @SaCheckPermission("nail:appointment:checkin")
    @Log(title = "美甲预约核销", businessType = BusinessType.UPDATE)
    @PostMapping("/{appointmentId}/checkin")
    public R<AppointmentVo> checkin(
        @PathVariable Long appointmentId,
        @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
        @Valid @RequestBody CheckinAppointmentRequest request) {
        return R.ok(appointmentService.checkin(appointmentId, requestId, request));
    }

    @SaCheckPermission("nail:appointment:no-show")
    @Log(title = "标记美甲预约爽约", businessType = BusinessType.UPDATE)
    @PostMapping("/{appointmentId}/no-show")
    public R<AppointmentVo> markNoShow(
        @PathVariable Long appointmentId,
        @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId) {
        return R.ok(appointmentService.markNoShow(appointmentId, requestId));
    }
}
