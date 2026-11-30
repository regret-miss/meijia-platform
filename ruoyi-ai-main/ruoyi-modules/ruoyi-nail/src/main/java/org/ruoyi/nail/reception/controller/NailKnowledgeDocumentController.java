package org.ruoyi.nail.reception.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.log.annotation.Log;
import org.ruoyi.common.log.enums.BusinessType;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.reception.dto.KnowledgeDocumentQuery;
import org.ruoyi.nail.reception.dto.KnowledgeDeleteRequest;
import org.ruoyi.nail.reception.dto.KnowledgeDocumentUploadRequest;
import org.ruoyi.nail.reception.dto.KnowledgeDocumentVo;
import org.ruoyi.nail.reception.dto.KnowledgeStateRequest;
import org.ruoyi.nail.reception.service.KnowledgeGovernanceService;
import org.ruoyi.nail.reception.service.KnowledgeDocumentService;
import org.ruoyi.nail.shared.NailConstants;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/nail/knowledge-documents")
public class NailKnowledgeDocumentController {
    private final KnowledgeDocumentService service;
    private final KnowledgeGovernanceService governanceService;

    @SaCheckPermission("nail:knowledge:list")
    @GetMapping
    public TableDataInfo<KnowledgeDocumentVo> list(@Valid KnowledgeDocumentQuery query, PageQuery pageQuery) {
        return service.list(query, pageQuery);
    }

    @SaCheckPermission("nail:knowledge:add")
    @Log(title = "导入接待知识文档", businessType = BusinessType.IMPORT)
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public R<KnowledgeDocumentVo> upload(
        @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
        @Valid @ModelAttribute KnowledgeDocumentUploadRequest request) {
        return R.ok(service.upload(requestId, request));
    }

    @SaCheckPermission("nail:knowledge:submit")
    @Log(title = "提交知识文档审核", businessType = BusinessType.UPDATE)
    @PostMapping("/{documentId}/submit-review")
    public R<KnowledgeDocumentVo> submitReview(@PathVariable Long documentId,
                                               @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
                                               @Valid @RequestBody KnowledgeStateRequest request) {
        return R.ok(governanceService.submitDocument(documentId, requestId, request));
    }

    @SaCheckPermission("nail:knowledge:review")
    @Log(title = "发布知识文档", businessType = BusinessType.UPDATE)
    @PostMapping("/{documentId}/approve")
    public R<KnowledgeDocumentVo> approve(@PathVariable Long documentId,
                                          @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
                                          @Valid @RequestBody KnowledgeStateRequest request) {
        return R.ok(governanceService.approveDocument(documentId, requestId, request));
    }

    @SaCheckPermission("nail:knowledge:review")
    @Log(title = "撤销知识文档", businessType = BusinessType.UPDATE)
    @PostMapping("/{documentId}/revoke")
    public R<KnowledgeDocumentVo> revoke(@PathVariable Long documentId,
                                         @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
                                         @Valid @RequestBody KnowledgeStateRequest request) {
        return R.ok(governanceService.revokeDocument(documentId, requestId, request));
    }

    @SaCheckPermission("nail:knowledge:reindex")
    @Log(title = "重建知识文档向量", businessType = BusinessType.UPDATE)
    @PostMapping("/{documentId}/reindex")
    public R<KnowledgeDocumentVo> reindex(@PathVariable Long documentId,
                                          @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
                                          @Valid @RequestBody KnowledgeStateRequest request) {
        return R.ok(governanceService.reindexDocument(documentId, requestId, request));
    }

    @SaCheckPermission("nail:knowledge:remove")
    @Log(title = "删除接待知识文档", businessType = BusinessType.DELETE)
    @DeleteMapping("/{documentId}")
    public R<Void> delete(@PathVariable Long documentId,
                          @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
                          @Valid @RequestBody KnowledgeDeleteRequest request) {
        service.delete(documentId, requestId, request.reason());
        return R.ok();
    }
}
