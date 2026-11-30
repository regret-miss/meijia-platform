package org.ruoyi.nail.consumer.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.consumer.domain.AgreementType;
import org.ruoyi.nail.consumer.domain.ConsumerAgreement;
import org.ruoyi.nail.consumer.service.ConsumerAgreementService;
import org.ruoyi.nail.shared.request.NailRequestIds;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;
import java.util.List;

/**
 * 协议版本管理（管理端）。门控必须跟 {@code nail.consumer}：它依赖的 {@code ConsumerAgreementService}
 * 由 ConsumerModuleConfiguration 在消费者模块开启时创建，改门控会让应用启动失败（缺 bean）。
 */
@RestController
@RequestMapping("/nail/agreements")
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "nail.consumer", name = "enabled", havingValue = "true")
public class NailAgreementController {
    private final ConsumerAgreementService agreements;
    private final NailOperatorProvider operator;

    @GetMapping("/{type}/versions")
    @SaCheckPermission("nail:agreement:list")
    public R<List<ConsumerAgreement>> history(@PathVariable AgreementType type) { return R.ok(agreements.history(type)); }

    @PostMapping
    @SaCheckPermission("nail:agreement:publish")
    public R<ConsumerAgreement> publish(@Valid @RequestBody PublishAgreement request,
        @RequestHeader("X-Request-Id") String requestId) {
        NailRequestIds.requireValid(requestId);
        return R.ok(agreements.publish(request.type(), request.version(), request.title(), request.content(), operator.currentUserId()));
    }

    public record PublishAgreement(@NotNull AgreementType type,
        @NotBlank @Pattern(regexp = "[a-zA-Z0-9._-]{1,40}") String version,
        @NotBlank @Size(max = 160) String title, @NotBlank @Size(max = 20000) String content) { }
}
