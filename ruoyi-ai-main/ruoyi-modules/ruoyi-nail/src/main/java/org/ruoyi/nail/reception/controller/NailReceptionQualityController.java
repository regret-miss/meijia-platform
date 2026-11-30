package org.ruoyi.nail.reception.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.reception.dto.ReceptionQualitySummaryVo;
import org.ruoyi.nail.reception.service.ReceptionQualityService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * 接待质量看板：试点期每日复盘的聚合入口。
 * from/to 缺省为最近 7 天；前端可据此扩展趋势图。
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/nail/reception-quality")
public class NailReceptionQualityController {
    private final ReceptionQualityService qualityService;

    @SaCheckPermission("nail:feedback:list")
    @GetMapping("/summary")
    public R<ReceptionQualitySummaryVo> summary(
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return R.ok(qualityService.summary(from, to));
    }
}