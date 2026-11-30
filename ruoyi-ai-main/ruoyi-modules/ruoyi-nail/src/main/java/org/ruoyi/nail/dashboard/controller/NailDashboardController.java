package org.ruoyi.nail.dashboard.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.dashboard.dto.DashboardOverviewVo;
import org.ruoyi.nail.dashboard.dto.DashboardQuery;
import org.ruoyi.nail.dashboard.dto.DashboardTradeMetricsVo;
import org.ruoyi.nail.dashboard.service.DashboardService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/nail/dashboard")
public class NailDashboardController {
    private final DashboardService dashboardService;

    @SaCheckPermission("nail:dashboard:overview")
    @GetMapping("/overview")
    public R<DashboardOverviewVo> overview(@Valid DashboardQuery query) {
        return R.ok(dashboardService.overview(query));
    }

    /** 交易域指标：设计生成、确认率、支付转化、派单/制作时长、质检一次通过率、退款率与售后率。 */
    @SaCheckPermission("nail:dashboard:overview")
    @GetMapping("/trade-metrics")
    public R<DashboardTradeMetricsVo> tradeMetrics(@Valid DashboardQuery query) {
        return R.ok(dashboardService.tradeMetrics(query));
    }
}
