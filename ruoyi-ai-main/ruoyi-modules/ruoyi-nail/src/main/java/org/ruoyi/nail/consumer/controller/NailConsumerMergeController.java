package org.ruoyi.nail.consumer.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.consumer.merge.ConsumerMergeRequestService;
import org.ruoyi.nail.consumer.merge.ConsumerMergeAssessmentService;
import org.ruoyi.nail.consumer.merge.ConsumerMergeExecutionService;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/nail/consumer-merges")
@ConditionalOnProperty(prefix="nail.consumer", name="enabled", havingValue="true")
@RequiredArgsConstructor
public class NailConsumerMergeController {
    private final ConsumerMergeRequestService requests;
    private final ConsumerMergeAssessmentService assessments;
    private final ConsumerMergeExecutionService executions;
    private final NailOperatorProvider operators;

    @GetMapping @SaCheckPermission("nail:consumer-merge:list")
    public R<List<ConsumerMergeRequestService.ReviewView>> list(@RequestParam(defaultValue="PENDING_REVIEW") ConsumerMergeRequestService.State status,
        @RequestParam(required=false) Long beforeId) { return R.ok(requests.queue(TenantHelper.getTenantId(), status, beforeId)); }

    @GetMapping("/{id}") @SaCheckPermission("nail:consumer-merge:list")
    public R<ConsumerMergeRequestService.ReviewView> get(@PathVariable Long id) { return R.ok(requests.review(TenantHelper.getTenantId(), id)); }

    @GetMapping("/{id}/assessment") @SaCheckPermission("nail:consumer-merge:review")
    public R<ConsumerMergeAssessmentService.Assessment> assess(@PathVariable Long id) {
        return R.ok(assessments.assess(TenantHelper.getTenantId(), id));
    }

    @PostMapping("/{id}/reject") @SaCheckPermission("nail:consumer-merge:review")
    public R<ConsumerMergeRequestService.ReviewView> reject(@PathVariable Long id, @Valid @RequestBody Reject input,
        @RequestHeader("X-Request-Id") String requestId) {
        return R.ok(requests.reject(TenantHelper.getTenantId(), operators.currentUserId(), id, input.version(), input.reason(), requestId));
    }


    public record Reject(@NotNull @Min(0) Integer version, @NotNull ConsumerMergeRequestService.Rejection reason) { }

    @PostMapping("/{id}/execute") @SaCheckPermission("nail:consumer-merge:execute")
    public R<ConsumerMergeRequestService.ReviewView> execute(@PathVariable Long id, @Valid @RequestBody Execute input,
        @RequestHeader("X-Request-Id") String requestId) {
        executions.execute(TenantHelper.getTenantId(), operators.currentUserId(), id, input.version(), input.digest(), requestId);
        return R.ok(requests.review(TenantHelper.getTenantId(), id));
    }

    @PostMapping("/{id}/rollback") @SaCheckPermission("nail:consumer-merge:rollback")
    public R<ConsumerMergeRequestService.ReviewView> rollback(@PathVariable Long id, @Valid @RequestBody Rollback input,
        @RequestHeader("X-Request-Id") String requestId) {
        executions.rollback(TenantHelper.getTenantId(), operators.currentUserId(), id, input.version(), input.reason(), requestId);
        return R.ok(requests.review(TenantHelper.getTenantId(), id));
    }
    public record Execute(@NotNull @Min(0) Integer version, @NotNull @Pattern(regexp="[a-f0-9]{64}") String digest) { }
    public record Rollback(@NotNull @Min(0) Integer version, @NotNull ConsumerMergeExecutionService.RollbackReason reason) { }
}
