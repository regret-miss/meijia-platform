package org.ruoyi.nail.reception.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.reception.dto.ReceptionEvalResultVo;
import org.ruoyi.nail.reception.service.ReceptionEvalService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 回归评测管理端入口：手动触发对当前租户的回归用例重放 + 查询最近结果趋势。
 * 重放会真实调用模型，权限与回归集管理保持一致（nail:regression:manage）。
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/nail/reception-eval")
public class NailReceptionEvalController {
    private final ReceptionEvalService evalService;

    @SaCheckPermission("nail:regression:manage")
    @PostMapping("/run")
    public R<List<ReceptionEvalResultVo>> run() {
        return R.ok(evalService.runCurrentTenant());
    }

    @SaCheckPermission("nail:regression:manage")
    @GetMapping("/recent")
    public R<List<ReceptionEvalResultVo>> recent(@RequestParam(defaultValue = "50") int limit) {
        return R.ok(evalService.recentCurrentTenant(limit));
    }
}