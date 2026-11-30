package org.ruoyi.nail.creation.consumer;

import cn.dev33.satoken.annotation.SaIgnore;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.security.ConsumerWebConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

@SaIgnore @RestController @RequestMapping("/open/nail/design-sessions") @RequiredArgsConstructor
@ConditionalOnProperty(prefix="nail.consumer",name="enabled",havingValue="true")
public class ConsumerDesignController {
    private final ConsumerDesignSessionService sessions;
    private final DesignRevisionService revisions;
    @PostMapping public R<ConsumerDesignTypes.SessionView> create(@RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal owner,
        @RequestHeader("X-Request-Id") String requestId,@Valid @RequestBody ConsumerDesignTypes.Create input) { return R.ok(sessions.create(owner,input,requestId)); }
    @GetMapping("/{id}") public R<ConsumerDesignTypes.SessionView> get(@PathVariable Long id,@RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal owner) { return R.ok(sessions.get(owner,id)); }
    @GetMapping public R<java.util.List<ConsumerDesignTypes.SessionListItem>> list(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal owner,
        @RequestParam(defaultValue = "20") int limit) { return R.ok(sessions.list(owner, limit)); }
    @PostMapping("/{id}/revision-requests")
    public R<ConsumerDesignTypes.SessionView> revise(@PathVariable Long id,
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal owner,
        @RequestHeader("X-Request-Id") String requestId, @Valid @RequestBody ConsumerDesignTypes.Revision input) {
        return R.ok(revisions.revise(owner, id, input, requestId));
    }
}
