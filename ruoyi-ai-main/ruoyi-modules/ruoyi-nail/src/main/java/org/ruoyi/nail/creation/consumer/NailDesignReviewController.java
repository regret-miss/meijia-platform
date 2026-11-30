package org.ruoyi.nail.creation.consumer;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import static org.ruoyi.nail.creation.consumer.ConsumerDesignTypes.*;

@RestController
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "nail.consumer", name = "enabled", havingValue = "true")
public class NailDesignReviewController {
    private final DesignVersionService versions;
    private final NailOperatorProvider operators;

    @GetMapping("/nail/design-reviews/queue")
    @SaCheckPermission("nail:design-review:list")
    public R<List<DesignVersionService.ReviewQueueItem>> queue(@RequestParam(defaultValue = "0") Long afterId) {
        return R.ok(versions.queue(TenantHelper.getTenantId(), afterId));
    }

    @PostMapping("/nail/design-versions/{id}/culture-review")
    @SaCheckPermission("nail:design-review:culture")
    public R<Candidate> culture(@PathVariable Long id, @Valid @RequestBody Review input, @RequestHeader("X-Request-Id") String requestId) {
        return R.ok(versions.review(TenantHelper.getTenantId(), operators.currentUserId(), id, ReviewKind.CULTURE, input, requestId));
    }

    @PostMapping("/nail/design-versions/{id}/craft-review")
    @SaCheckPermission("nail:design-review:craft")
    public R<Candidate> craft(@PathVariable Long id, @Valid @RequestBody Review input, @RequestHeader("X-Request-Id") String requestId) {
        return R.ok(versions.review(TenantHelper.getTenantId(), operators.currentUserId(), id, ReviewKind.CRAFT, input, requestId));
    }
}
