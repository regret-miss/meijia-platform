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

@RestController
@RequestMapping("/nail/design-handoffs")
@RequiredArgsConstructor
@ConditionalOnProperty(prefix="nail.consumer",name="enabled",havingValue="true")
public class NailDesignHandoffController {
    private final DesignHandoffService handoffs;
    private final NailOperatorProvider operators;

    @GetMapping @SaCheckPermission("nail:design-handoff:list")
    public R<List<DesignHandoffService.Item>> queue(@RequestParam(defaultValue="0") Long afterId) {
        return R.ok(handoffs.queue(TenantHelper.getTenantId(),afterId));
    }

    @PostMapping("/{taskId}/claim") @SaCheckPermission("nail:design-handoff:claim")
    public R<DesignHandoffService.Item> claim(@PathVariable Long taskId,@Valid @RequestBody ConsumerDesignTypes.Command input,
        @RequestHeader("X-Request-Id") String request) {
        return R.ok(handoffs.claim(TenantHelper.getTenantId(),operators.currentUserId(),taskId,input,request));
    }
}
