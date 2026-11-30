package org.ruoyi.nail.customer.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.log.annotation.Log;
import org.ruoyi.common.log.enums.BusinessType;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.customer.dto.ChangeContactStatusRequest;
import org.ruoyi.nail.customer.dto.ContactOperationReasonRequest;
import org.ruoyi.nail.customer.dto.ContactOperationVo;
import org.ruoyi.nail.customer.dto.ContactQuery;
import org.ruoyi.nail.customer.dto.ContactVo;
import org.ruoyi.nail.customer.dto.MergeContactIdentityRequest;
import org.ruoyi.nail.customer.service.ContactGovernanceService;
import org.ruoyi.nail.shared.NailConstants;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/nail/contacts")
public class NailContactController {
    private final ContactGovernanceService contactService;

    @SaCheckPermission("nail:contact:list")
    @GetMapping
    public TableDataInfo<ContactVo> list(@Valid ContactQuery query, PageQuery pageQuery) {
        return contactService.list(query, pageQuery);
    }

    @SaCheckPermission("nail:contact:query")
    @GetMapping("/{contactId}")
    public R<ContactVo> get(@PathVariable Long contactId) {
        return R.ok(contactService.get(contactId));
    }

    @SaCheckPermission("nail:contact:query")
    @GetMapping("/{contactId}/operations")
    public R<List<ContactOperationVo>> operations(@PathVariable Long contactId) {
        return R.ok(contactService.operations(contactId));
    }

    @SaCheckPermission("nail:contact:manage")
    @Log(title = "联系人分类变更", businessType = BusinessType.UPDATE)
    @PostMapping("/{contactId}/status")
    public R<ContactVo> changeStatus(@PathVariable Long contactId,
                                     @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
                                     @Valid @RequestBody ChangeContactStatusRequest request) {
        return R.ok(contactService.changeStatus(contactId, requestId, request));
    }

    @SaCheckPermission("nail:contact:manage")
    @Log(title = "渠道身份合并", businessType = BusinessType.UPDATE)
    @PostMapping("/{contactId}/merge")
    public R<ContactVo> mergeIdentity(@PathVariable Long contactId,
                                      @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
                                      @Valid @RequestBody MergeContactIdentityRequest request) {
        return R.ok(contactService.mergeIdentity(contactId, requestId, request));
    }

    @SaCheckPermission("nail:contact:manage")
    @Log(title = "渠道身份解绑", businessType = BusinessType.UPDATE)
    @PostMapping("/{contactId}/unbind")
    public R<ContactVo> unbindIdentity(@PathVariable Long contactId,
                                       @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
                                       @Valid @RequestBody ContactOperationReasonRequest request) {
        return R.ok(contactService.unbindIdentity(contactId, requestId, request));
    }

    @SaCheckPermission("nail:contact:rollback")
    @Log(title = "联系人治理回滚", businessType = BusinessType.UPDATE)
    @PostMapping("/{contactId}/operations/{operationId}/rollback")
    public R<ContactVo> rollback(@PathVariable Long contactId,
                                 @PathVariable Long operationId,
                                 @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
                                 @Valid @RequestBody ContactOperationReasonRequest request) {
        return R.ok(contactService.rollback(contactId, operationId, requestId, request));
    }
}
