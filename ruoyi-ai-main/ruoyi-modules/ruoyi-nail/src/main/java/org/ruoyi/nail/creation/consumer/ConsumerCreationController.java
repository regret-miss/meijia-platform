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
@RequestMapping("/open/nail/creation/tasks")
@RequiredArgsConstructor
@ConditionalOnProperty(prefix="nail.consumer", name="enabled", havingValue="true")
public class ConsumerCreationController {
    private final ConsumerDesignSessionService sessions;

    @PostMapping
    public R<ConsumerDesignTypes.TaskView> create(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal owner,
        @RequestHeader("X-Request-Id") String requestId, @Valid @RequestBody ConsumerDesignTypes.Create input) {
        // Replaying initial creation still returns the original task even after subsequent revisions.
        var session = sessions.create(owner, input, requestId);
        return R.ok(session.history().get(0));
    }

    @GetMapping("/{id}")
    public R<ConsumerDesignTypes.TaskView> get(@PathVariable Long id,
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal owner) {
        return R.ok(sessions.task(owner, id));
    }
}
