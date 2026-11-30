package org.ruoyi.nail.reception.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.log.annotation.Log;
import org.ruoyi.common.log.enums.BusinessType;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.reception.dto.ChannelMessageVo;
import org.ruoyi.nail.reception.dto.AbandonAppointmentDraftRequest;
import org.ruoyi.nail.reception.dto.AppointmentDraftVo;
import org.ruoyi.nail.reception.dto.ConfirmAppointmentDraftRequest;
import org.ruoyi.nail.reception.dto.ConversationQuery;
import org.ruoyi.nail.reception.dto.ConversationVo;
import org.ruoyi.nail.reception.dto.ConversationStateRequest;
import org.ruoyi.nail.reception.dto.ManualReplyRequest;
import org.ruoyi.nail.reception.dto.UpdateAppointmentDraftRequest;
import org.ruoyi.nail.reception.service.AppointmentDraftService;
import org.ruoyi.nail.reception.service.ReceptionInboxService;
import org.ruoyi.nail.shared.NailConstants;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/nail/conversations")
public class NailConversationController {
    private final ReceptionInboxService service;
    private final AppointmentDraftService appointmentDraftService;

    @SaCheckPermission("nail:conversation:list")
    @GetMapping
    public TableDataInfo<ConversationVo> list(@Valid ConversationQuery query, PageQuery pageQuery) {
        return service.listConversations(query, pageQuery);
    }

    @SaCheckPermission("nail:conversation:query")
    @GetMapping("/{conversationId}")
    public R<ConversationVo> get(@PathVariable Long conversationId) {
        return R.ok(service.getConversation(conversationId));
    }

    @SaCheckPermission("nail:conversation:query")
    @GetMapping("/{conversationId}/messages")
    public R<List<ChannelMessageVo>> timeline(@PathVariable Long conversationId) {
        return R.ok(service.timeline(conversationId));
    }

    @SaCheckPermission("nail:appointment-draft:query")
    @GetMapping("/{conversationId}/appointment-draft")
    public R<AppointmentDraftVo> getAppointmentDraft(@PathVariable Long conversationId) {
        return R.ok(appointmentDraftService.get(conversationId));
    }

    @SaCheckPermission("nail:appointment-draft:edit")
    @Log(title = "更新接待预约草稿", businessType = BusinessType.UPDATE)
    @PutMapping("/{conversationId}/appointment-draft")
    public R<AppointmentDraftVo> updateAppointmentDraft(
        @PathVariable Long conversationId,
        @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
        @Valid @RequestBody UpdateAppointmentDraftRequest request) {
        return R.ok(appointmentDraftService.update(conversationId, requestId, request));
    }

    @SaCheckPermission("nail:appointment-draft:confirm")
    @Log(title = "确认接待预约草稿", businessType = BusinessType.INSERT)
    @PostMapping("/{conversationId}/appointment-draft/confirm")
    public R<AppointmentDraftVo> confirmAppointmentDraft(
        @PathVariable Long conversationId,
        @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
        @Valid @RequestBody ConfirmAppointmentDraftRequest request) {
        return R.ok(appointmentDraftService.confirm(conversationId, requestId, request));
    }

    @SaCheckPermission("nail:appointment-draft:abandon")
    @Log(title = "放弃接待预约草稿", businessType = BusinessType.UPDATE)
    @PostMapping("/{conversationId}/appointment-draft/abandon")
    public R<AppointmentDraftVo> abandonAppointmentDraft(
        @PathVariable Long conversationId,
        @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
        @Valid @RequestBody AbandonAppointmentDraftRequest request) {
        return R.ok(appointmentDraftService.abandon(conversationId, requestId, request));
    }

    @SaCheckPermission("nail:conversation:reply")
    @Log(title = "人工回复接待会话", businessType = BusinessType.INSERT)
    @PostMapping("/{conversationId}/reply")
    public R<ChannelMessageVo> reply(@PathVariable Long conversationId,
                                     @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
                                     @Valid @RequestBody ManualReplyRequest request) {
        return R.ok(service.reply(conversationId, request.inboundMessageId(), requestId, request.content()));
    }

    @SaCheckPermission("nail:conversation:resume")
    @Log(title = "恢复 AI 接待", businessType = BusinessType.UPDATE)
    @PostMapping("/{conversationId}/resume-ai")
    public R<ConversationVo> resumeAi(@PathVariable Long conversationId,
                                     @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
                                     @Valid @RequestBody ConversationStateRequest request) {
        return R.ok(service.resumeAi(conversationId, requestId, request.reason()));
    }

    @SaCheckPermission("nail:conversation:close")
    @Log(title = "关闭接待会话", businessType = BusinessType.UPDATE)
    @PostMapping("/{conversationId}/close")
    public R<ConversationVo> close(@PathVariable Long conversationId,
                                  @RequestHeader(NailConstants.REQUEST_ID_HEADER) String requestId,
                                  @Valid @RequestBody ConversationStateRequest request) {
        return R.ok(service.closeConversation(conversationId, requestId, request.reason()));
    }
}
