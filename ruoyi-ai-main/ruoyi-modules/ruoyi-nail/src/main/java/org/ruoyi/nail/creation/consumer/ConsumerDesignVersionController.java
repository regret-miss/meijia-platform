package org.ruoyi.nail.creation.consumer;

import cn.dev33.satoken.annotation.SaIgnore;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.security.ConsumerWebConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

@SaIgnore
@RestController
@RequestMapping("/open/nail/design-versions")
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "nail.consumer", name = "enabled", havingValue = "true")
public class ConsumerDesignVersionController {
    private final DesignVersionService versions;

    @PostMapping("/{id}/confirm")
    public R<ConsumerDesignTypes.SessionView> confirm(@PathVariable Long id,
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal owner,
        @RequestHeader("X-Request-Id") String requestId, @Valid @RequestBody ConsumerDesignTypes.Command command) {
        return R.ok(versions.confirm(owner, id, command, requestId));
    }
}
