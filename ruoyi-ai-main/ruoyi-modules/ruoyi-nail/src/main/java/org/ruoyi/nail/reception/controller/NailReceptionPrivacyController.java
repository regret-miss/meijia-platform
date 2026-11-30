package org.ruoyi.nail.reception.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.log.annotation.Log;
import org.ruoyi.common.log.enums.BusinessType;
import org.ruoyi.nail.reception.dto.DataSubjectAuditVo;
import org.ruoyi.nail.reception.dto.DataSubjectExportVo;
import org.ruoyi.nail.reception.dto.DataSubjectRequest;
import org.ruoyi.nail.reception.dto.ReceptionRetentionPolicyVo;
import org.ruoyi.nail.reception.service.ReceptionPrivacyService;
import org.ruoyi.nail.shared.NailConstants;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/nail/privacy")
public class NailReceptionPrivacyController {
    private final ReceptionPrivacyService privacyService;

    @SaCheckPermission("nail:privacy:export")
    @Log(title = "导出客户数据", businessType = BusinessType.EXPORT)
    @PostMapping("/channel-users/{channelUserId}/export")
    public R<DataSubjectExportVo> export(@PathVariable Long channelUserId,
                                         @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
                                         @Valid @RequestBody DataSubjectRequest request) {
        return R.ok(privacyService.export(channelUserId, requestId, request.reason()));
    }

    @SaCheckPermission("nail:privacy:erase")
    @Log(title = "删除客户数据", businessType = BusinessType.DELETE)
    @PostMapping("/channel-users/{channelUserId}/erase")
    public R<DataSubjectAuditVo> erase(@PathVariable Long channelUserId,
                                       @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
                                       @Valid @RequestBody DataSubjectRequest request) {
        return R.ok(privacyService.erase(channelUserId, requestId, request.reason()));
    }

    @SaCheckPermission("nail:privacy:audit")
    @GetMapping("/requests/{requestId}")
    public R<DataSubjectAuditVo> audit(@PathVariable Long requestId) {
        return R.ok(privacyService.getAudit(requestId));
    }

    @SaCheckPermission("nail:privacy:export")
    @GetMapping("/requests/{requestId}/export")
    public R<DataSubjectExportVo> exportedData(@PathVariable Long requestId) {
        return R.ok(privacyService.getExport(requestId));
    }

    @SaCheckPermission("nail:privacy:audit")
    @GetMapping("/retention-policy")
    public R<ReceptionRetentionPolicyVo> retentionPolicy() {
        return R.ok(privacyService.retentionPolicy());
    }
}
