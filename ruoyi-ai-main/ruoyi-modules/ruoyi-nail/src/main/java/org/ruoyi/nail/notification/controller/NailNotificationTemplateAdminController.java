package org.ruoyi.nail.notification.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.idempotent.annotation.RepeatSubmit;
import org.ruoyi.common.log.annotation.Log;
import org.ruoyi.common.log.enums.BusinessType;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.notification.domain.NailNotificationTemplate;
import org.ruoyi.nail.notification.service.NotificationTemplateService;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 通知文案配置（V065）。这里只维护"届时用什么文案"；是否派发仍由 outbox 事件类型与
 * {@code NotificationDispatcher} 的代码常量表决定，因此停用/删除模板不会停止通知本身。
 *
 * <p>不挂 {@code nail.consumer} 门控：模板表 Mapper 由 {@code TradeConfiguration} 的
 * {@code @MapperScan} 注册，消费者模块关闭时配置页仍应可用。
 */
@RestController
@RequestMapping("/nail/notification-templates")
@RequiredArgsConstructor
public class NailNotificationTemplateAdminController {

    private final NotificationTemplateService templates;
    private final NailOperatorProvider operators;

    @GetMapping
    @SaCheckPermission("nail:notification-template:list")
    public TableDataInfo<NailNotificationTemplate> list(@RequestParam(required = false) String templateCode,
        @RequestParam(required = false) Boolean enabled, PageQuery pageQuery) {
        return templates.list(TenantHelper.getTenantId(), templateCode, enabled, pageQuery);
    }

    @PostMapping
    @SaCheckPermission("nail:notification-template:create")
    @Log(title = "通知模板", businessType = BusinessType.INSERT)
    @RepeatSubmit
    public R<NailNotificationTemplate> create(@Valid @RequestBody TemplateBody body) {
        return R.ok(templates.create(TenantHelper.getTenantId(), operators.currentUserId(), body.toCommand()));
    }

    @PutMapping("/{templateId}")
    @SaCheckPermission("nail:notification-template:edit")
    @Log(title = "通知模板", businessType = BusinessType.UPDATE)
    @RepeatSubmit
    public R<NailNotificationTemplate> update(@PathVariable long templateId,
        @Valid @RequestBody TemplateUpdateBody body) {
        return R.ok(templates.update(TenantHelper.getTenantId(), operators.currentUserId(), templateId,
            new NotificationTemplateService.Command(null, body.bizType(), body.title(), body.body(),
                body.enabled(), body.remark())));
    }

    @DeleteMapping("/{templateId}")
    @SaCheckPermission("nail:notification-template:remove")
    @Log(title = "通知模板", businessType = BusinessType.DELETE)
    public R<Void> delete(@PathVariable long templateId) {
        templates.delete(TenantHelper.getTenantId(), templateId);
        return R.ok();
    }

    public record TemplateBody(@NotBlank String templateCode, @NotBlank String bizType, @NotBlank String title,
        @NotBlank String body, Boolean enabled, String remark) {
        NotificationTemplateService.Command toCommand() {
            return new NotificationTemplateService.Command(templateCode, bizType, title, body, enabled, remark);
        }
    }

    /** 事件类型不可改：它是既有站内通知的追溯键（{@code nail_notification.template_code}）。 */
    public record TemplateUpdateBody(@NotBlank String bizType, @NotBlank String title, @NotBlank String body,
        Boolean enabled, String remark) {
    }
}