package org.ruoyi.nail.reception.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.reception.dto.ReceptionRunVo;
import org.ruoyi.nail.reception.service.ReceptionRunQueryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/nail/reception-runs")
public class NailReceptionRunController {
    private final ReceptionRunQueryService service;

    @SaCheckPermission("nail:reception-run:query")
    @GetMapping("/{runId}")
    public R<ReceptionRunVo> get(@PathVariable Long runId) {
        return R.ok(service.get(runId));
    }
}
