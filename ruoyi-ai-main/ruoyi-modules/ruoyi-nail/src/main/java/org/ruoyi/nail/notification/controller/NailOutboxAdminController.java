package org.ruoyi.nail.notification.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.notification.domain.NailOutboxEvent;
import org.ruoyi.nail.notification.domain.NailOutboxStatusCount;
import org.ruoyi.nail.notification.service.OutboxQueryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Outbox exception queue for operations: watch dispatch failures and re-enable repaired events. */
@RestController
@RequestMapping("/nail/outbox-events")
@RequiredArgsConstructor
public class NailOutboxAdminController {

    private final OutboxQueryService outbox;

    @GetMapping
    @SaCheckPermission("nail:outbox-event:list")
    public TableDataInfo<NailOutboxEvent> list(@RequestParam(required = false) String status,
        PageQuery pageQuery) {
        return outbox.listRecent(TenantHelper.getTenantId(), status, pageQuery);
    }

    @GetMapping("/summary")
    @SaCheckPermission("nail:outbox-event:list")
    public R<List<NailOutboxStatusCount>> summary() {
        return R.ok(outbox.statusCounts(TenantHelper.getTenantId()));
    }

    @PostMapping("/{eventId}/retry")
    @SaCheckPermission("nail:outbox-event:retry")
    public R<Void> retry(@PathVariable long eventId) {
        outbox.retryDead(TenantHelper.getTenantId(), eventId);
        return R.ok();
    }
}