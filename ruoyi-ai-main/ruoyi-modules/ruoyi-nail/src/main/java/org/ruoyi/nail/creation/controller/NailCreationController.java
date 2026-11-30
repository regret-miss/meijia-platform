package org.ruoyi.nail.creation.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.log.annotation.Log;
import org.ruoyi.common.log.enums.BusinessType;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.creation.dto.CreateCreationTaskRequest;
import org.ruoyi.nail.creation.dto.CreationTaskQuery;
import org.ruoyi.nail.creation.dto.CreationTaskVo;
import org.ruoyi.nail.creation.service.CreationApplicationService;
import org.ruoyi.nail.creation.service.CreationTaskQueryService;
import org.ruoyi.nail.shared.NailConstants;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;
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
@RequestMapping("/nail/creation/tasks")
public class NailCreationController {

    private final CreationApplicationService applicationService;
    private final CreationTaskQueryService queryService;
    private final TenantFeatureGuard featureGuard;

    @SaCheckPermission("nail:creation:create")
    @Log(title = "AI美甲创作", businessType = BusinessType.INSERT)
    @PostMapping
    public R<CreationTaskVo> create(
        @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
        @Validated @RequestBody CreateCreationTaskRequest request) {
        return R.ok(applicationService.createTask(requestId, request));
    }

    @SaCheckPermission("nail:creation:list")
    @GetMapping
    public TableDataInfo<CreationTaskVo> list(CreationTaskQuery query, PageQuery pageQuery) {
        String tenantId = featureGuard.requireFeature(NailConstants.FEATURE_CREATION);
        return queryService.listTasks(tenantId, query, pageQuery);
    }

    @SaCheckPermission("nail:creation:query")
    @GetMapping("/{taskId}")
    public R<CreationTaskVo> get(@PathVariable Long taskId) {
        String tenantId = featureGuard.requireFeature(NailConstants.FEATURE_CREATION);
        return R.ok(queryService.getTask(tenantId, taskId));
    }
}
