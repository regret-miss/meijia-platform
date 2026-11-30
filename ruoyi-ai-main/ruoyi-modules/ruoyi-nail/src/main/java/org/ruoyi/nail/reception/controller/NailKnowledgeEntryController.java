package org.ruoyi.nail.reception.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.log.annotation.Log;
import org.ruoyi.common.log.enums.BusinessType;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.reception.dto.KnowledgeEntryQuery;
import org.ruoyi.nail.reception.dto.KnowledgeDeleteRequest;
import org.ruoyi.nail.reception.dto.KnowledgeEntryRequest;
import org.ruoyi.nail.reception.dto.KnowledgeEntryVo;
import org.ruoyi.nail.reception.dto.KnowledgeStateRequest;
import org.ruoyi.nail.reception.service.KnowledgeGovernanceService;
import org.ruoyi.nail.reception.service.KnowledgeEntryService;
import org.ruoyi.nail.shared.NailConstants;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/nail/knowledge-entries")
public class NailKnowledgeEntryController {
    private final KnowledgeEntryService service;
    private final KnowledgeGovernanceService governanceService;

    @SaCheckPermission("nail:knowledge:list")
    @GetMapping
    public TableDataInfo<KnowledgeEntryVo> list(@Valid KnowledgeEntryQuery query, PageQuery pageQuery) {
        return service.list(query, pageQuery);
    }

    @SaCheckPermission("nail:knowledge:query")
    @GetMapping("/{entryId}")
    public R<KnowledgeEntryVo> get(@PathVariable Long entryId) {
        return R.ok(service.get(entryId));
    }

    @SaCheckPermission("nail:knowledge:add")
    @Log(title = "新增接待知识", businessType = BusinessType.INSERT)
    @PostMapping
    public R<KnowledgeEntryVo> create(@RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
                                      @Valid @RequestBody KnowledgeEntryRequest request) {
        return R.ok(service.create(requestId, request));
    }

    @SaCheckPermission("nail:knowledge:edit")
    @Log(title = "修改接待知识", businessType = BusinessType.UPDATE)
    @PutMapping("/{entryId}")
    public R<KnowledgeEntryVo> update(@PathVariable Long entryId,
                                      @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
                                      @Valid @RequestBody KnowledgeEntryRequest request) {
        return R.ok(service.update(entryId, requestId, request));
    }

    @SaCheckPermission("nail:knowledge:submit")
    @Log(title = "提交接待知识审核", businessType = BusinessType.UPDATE)
    @PostMapping("/{entryId}/submit-review")
    public R<KnowledgeEntryVo> submitReview(@PathVariable Long entryId,
                                            @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
                                            @Valid @RequestBody KnowledgeStateRequest request) {
        return R.ok(governanceService.submitEntry(entryId, requestId, request));
    }

    @SaCheckPermission("nail:knowledge:review")
    @Log(title = "发布接待知识", businessType = BusinessType.UPDATE)
    @PostMapping("/{entryId}/approve")
    public R<KnowledgeEntryVo> approve(@PathVariable Long entryId,
                                       @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
                                       @Valid @RequestBody KnowledgeStateRequest request) {
        return R.ok(governanceService.approveEntry(entryId, requestId, request));
    }

    @SaCheckPermission("nail:knowledge:review")
    @Log(title = "撤销接待知识", businessType = BusinessType.UPDATE)
    @PostMapping("/{entryId}/revoke")
    public R<KnowledgeEntryVo> revoke(@PathVariable Long entryId,
                                      @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
                                      @Valid @RequestBody KnowledgeStateRequest request) {
        return R.ok(governanceService.revokeEntry(entryId, requestId, request));
    }

    @SaCheckPermission("nail:knowledge:reindex")
    @Log(title = "重建接待知识向量", businessType = BusinessType.UPDATE)
    @PostMapping("/{entryId}/reindex")
    public R<KnowledgeEntryVo> reindex(@PathVariable Long entryId,
                                       @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
                                       @Valid @RequestBody KnowledgeStateRequest request) {
        return R.ok(governanceService.reindexEntry(entryId, requestId, request));
    }

    @SaCheckPermission("nail:knowledge:remove")
    @Log(title = "删除接待知识", businessType = BusinessType.DELETE)
    @DeleteMapping("/{entryId}")
    public R<Void> delete(@PathVariable Long entryId,
                          @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
                          @Valid @RequestBody KnowledgeDeleteRequest request) {
        service.delete(entryId, requestId, request.reason());
        return R.ok();
    }
}
