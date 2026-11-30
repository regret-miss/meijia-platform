package org.ruoyi.nail.booking.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.log.annotation.Log;
import org.ruoyi.common.log.enums.BusinessType;
import org.ruoyi.nail.booking.dto.CreateScheduleSlotRequest;
import org.ruoyi.nail.booking.dto.ScheduleSlotQuery;
import org.ruoyi.nail.booking.dto.ScheduleSlotVo;
import org.ruoyi.nail.booking.service.ScheduleSlotService;
import org.ruoyi.nail.shared.NailConstants;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/nail/schedule-slots")
public class NailScheduleSlotController {

    private final ScheduleSlotService scheduleSlotService;

    @SaCheckPermission("nail:schedule:create")
    @Log(title = "美甲预约时段", businessType = BusinessType.INSERT)
    @PostMapping
    public R<ScheduleSlotVo> create(
        @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
        @Valid @RequestBody CreateScheduleSlotRequest request) {
        return R.ok(scheduleSlotService.create(requestId, request));
    }

    @SaCheckPermission("nail:schedule:list")
    @GetMapping("/available")
    public R<List<ScheduleSlotVo>> available(@Valid ScheduleSlotQuery query) {
        return R.ok(scheduleSlotService.available(query));
    }
}
