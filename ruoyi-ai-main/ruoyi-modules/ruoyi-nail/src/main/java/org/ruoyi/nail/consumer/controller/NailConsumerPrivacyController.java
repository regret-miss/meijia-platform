package org.ruoyi.nail.consumer.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.consumer.privacy.ConsumerPrivacyService;
import org.ruoyi.nail.shared.request.NailRequestIds;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;
import java.util.List;

/**
 * 消费者隐私工单审核（管理端）。门控必须跟 {@code nail.consumer}：它依赖的 {@code ConsumerPrivacyService}
 * 由 ConsumerModuleConfiguration 在消费者模块开启时创建，改门控会让应用启动失败（缺 bean）。
 * 因此本地要验这个页面，必须先把消费者模块打开（见 application-consumer.example.yml）。
 */
@RestController
@RequestMapping("/nail/consumer-privacy")
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "nail.consumer", name = "enabled", havingValue = "true")
public class NailConsumerPrivacyController {
    private final ConsumerPrivacyService privacy;
    private final NailOperatorProvider operators;

    @GetMapping
    @SaCheckPermission("nail:consumer-privacy:list")
    public R<List<ConsumerPrivacyService.ReviewItem>> queue(@RequestParam(defaultValue = "0") Long afterId) {
        return R.ok(privacy.reviewQueue(TenantHelper.getTenantId(), afterId));
    }

    @GetMapping("/{id}")
    @SaCheckPermission("nail:consumer-privacy:review")
    public R<ConsumerPrivacyService.ReviewDetail> detail(@PathVariable Long id,
        @RequestHeader(value = "X-Request-Id", required = false) String requestId) {
        return R.ok(privacy.reviewDetail(TenantHelper.getTenantId(), id, operators.currentUserId(), NailRequestIds.forRead(requestId)));
    }

    @PostMapping("/{id}/review")
    @SaCheckPermission("nail:consumer-privacy:review")
    public R<ConsumerPrivacyService.RequestView> review(@PathVariable Long id, @Valid @RequestBody Review review,
        @RequestHeader("X-Request-Id") String requestId) {
        return R.ok(privacy.review(TenantHelper.getTenantId(), id, operators.currentUserId(), review.decision(), review.reason(), requestId));
    }

    public record Review(@NotNull ConsumerPrivacyService.ReviewDecision decision,
                         @NotNull ConsumerPrivacyService.ReviewReason reason) { }
}
