package org.ruoyi.nail.reception.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.log.annotation.Log;
import org.ruoyi.common.log.enums.BusinessType;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.reception.dto.AssignHandoffRequest;
import org.ruoyi.nail.reception.dto.HandoffTaskQuery;
import org.ruoyi.nail.reception.dto.HandoffTaskVo;
import org.ruoyi.nail.reception.dto.ResolveHandoffRequest;
import org.ruoyi.nail.reception.service.ReceptionInboxService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.ruoyi.nail.shared.NailConstants;

@RestController
@RequiredArgsConstructor
@RequestMapping("/nail/handoff-tasks")
public class NailHandoffTaskController {
    private final ReceptionInboxService service;

    @SaCheckPermission("nail:handoff:list")
    @GetMapping
    public TableDataInfo<HandoffTaskVo> list(@Valid HandoffTaskQuery query, PageQuery pageQuery) {
        return service.listHandoffs(query, pageQuery);
    }

    @SaCheckPermission("nail:handoff:query")
    @GetMapping("/{taskId}")
    public R<HandoffTaskVo> get(@PathVariable Long taskId) {
        return R.ok(service.getHandoff(taskId));
    }

    @SaCheckPermission("nail:handoff:assign")
    @Log(title = "分配人工接管任务", businessType = BusinessType.UPDATE)
    @PostMapping("/{taskId}/assign")
    public R<HandoffTaskVo> assign(@PathVariable Long taskId,
                                   @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
                                   @Valid @RequestBody AssignHandoffRequest request) {
        return R.ok(service.assign(taskId, requestId, request.assigneeId()));
    }

    @SaCheckPermission("nail:handoff:resolve")
    @Log(title = "完成人工接管任务", businessType = BusinessType.UPDATE)
    @PostMapping("/{taskId}/resolve")
    public R<HandoffTaskVo> resolve(@PathVariable Long taskId,
                                    @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
                                    @Valid @RequestBody ResolveHandoffRequest request) {
        return R.ok(service.resolve(taskId, requestId, request.note()));
    }
}
