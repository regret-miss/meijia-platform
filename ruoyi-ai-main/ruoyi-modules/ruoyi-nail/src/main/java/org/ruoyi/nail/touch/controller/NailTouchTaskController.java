package org.ruoyi.nail.touch.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.log.annotation.Log;
import org.ruoyi.common.log.enums.BusinessType;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.shared.NailConstants;
import org.ruoyi.nail.touch.dto.CancelTouchTaskRequest;
import org.ruoyi.nail.touch.dto.TouchTaskQuery;
import org.ruoyi.nail.touch.dto.TouchTaskVo;
import org.ruoyi.nail.touch.service.TouchTaskService;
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
@RequestMapping("/nail/touch-tasks")
public class NailTouchTaskController {
    private final TouchTaskService touchTaskService;

    @SaCheckPermission("nail:touch-task:list")
    @GetMapping
    public TableDataInfo<TouchTaskVo> list(@Valid TouchTaskQuery query, PageQuery pageQuery) {
        return touchTaskService.list(query, pageQuery);
    }

    @SaCheckPermission("nail:touch-task:query")
    @GetMapping("/{taskId}")
    public R<TouchTaskVo> get(@PathVariable Long taskId) {
        return R.ok(touchTaskService.get(taskId));
    }

    @SaCheckPermission("nail:touch-task:retry")
    @Log(title = "重试客户触达任务", businessType = BusinessType.UPDATE)
    @PostMapping("/{taskId}/retry")
    public R<TouchTaskVo> retry(@PathVariable Long taskId,
                               @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId) {
        return R.ok(touchTaskService.retry(taskId, requestId));
    }

    @SaCheckPermission("nail:touch-task:cancel")
    @Log(title = "取消客户触达任务", businessType = BusinessType.UPDATE)
    @PostMapping("/{taskId}/cancel")
    public R<TouchTaskVo> cancel(@PathVariable Long taskId,
                                @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
                                @Valid @RequestBody CancelTouchTaskRequest request) {
        return R.ok(touchTaskService.cancel(taskId, requestId, request.getReason()));
    }
}

