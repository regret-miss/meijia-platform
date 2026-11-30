package org.ruoyi.nail.artisan.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.artisan.domain.NailOrderAssignment;
import org.ruoyi.nail.artisan.service.AssignmentService;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Dispatch endpoints: operators dispatch offers, artisan-role admins accept or reject their own
 * offers. The acting user must map to the assigned artisan row for accept/reject.
 */
@RestController
@RequestMapping("/nail/assignments")
@RequiredArgsConstructor
public class NailAssignmentAdminController {

    private final AssignmentService assignments;
    private final NailOperatorProvider operators;

    public record DispatchInput(Long orderId, Long artisanId) {}
    public record RejectInput(String reason) {}

    @PostMapping("/dispatch")
    @SaCheckPermission("nail:assignment:assign")
    public R<NailOrderAssignment> dispatch(@RequestBody DispatchInput input,
        @RequestHeader("X-Request-Id") String requestId) {
        return R.ok(assignments.dispatch(TenantHelper.getTenantId(), input.orderId(), input.artisanId(),
            requestId, operators.currentUserId()));
    }

    @PostMapping("/{assignmentId}/accept")
    @SaCheckPermission("nail:assignment:respond")
    public R<NailOrderAssignment> accept(@PathVariable long assignmentId,
        @RequestHeader("X-Request-Id") String requestId) {
        return R.ok(assignments.accept(TenantHelper.getTenantId(), assignmentId, requestId,
            operators.currentUserId()));
    }

    @PostMapping("/{assignmentId}/reject")
    @SaCheckPermission("nail:assignment:respond")
    public R<NailOrderAssignment> reject(@PathVariable long assignmentId, @RequestBody RejectInput input,
        @RequestHeader("X-Request-Id") String requestId) {
        return R.ok(assignments.reject(TenantHelper.getTenantId(), assignmentId, requestId, input.reason(),
            operators.currentUserId()));
    }

    @GetMapping("/pending")
    @SaCheckPermission("nail:assignment:respond")
    public R<List<NailOrderAssignment>> pending() {
        return R.ok(assignments.pendingForActor(TenantHelper.getTenantId(), operators.currentUserId()));
    }

    @GetMapping("/order/{orderId}")
    @SaCheckPermission("nail:assignment:list")
    public R<List<NailOrderAssignment>> byOrder(@PathVariable long orderId) {
        return R.ok(assignments.listByOrder(TenantHelper.getTenantId(), orderId));
    }
}
