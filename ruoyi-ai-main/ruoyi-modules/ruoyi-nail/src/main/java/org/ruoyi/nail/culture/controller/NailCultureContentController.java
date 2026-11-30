package org.ruoyi.nail.culture.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.culture.service.CultureContentService;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import static org.ruoyi.nail.culture.service.CultureContentTypes.*;

@RestController
@RequestMapping("/nail/culture")
@RequiredArgsConstructor
public class NailCultureContentController {
    private final CultureContentService content;
    private final NailOperatorProvider operators;

    @GetMapping("/elements") @SaCheckPermission("nail:culture:list")
    public R<List<ElementView>> list(@RequestParam Long ipId, @RequestParam(defaultValue="0") Long afterId) {
        return R.ok(content.elements(TenantHelper.getTenantId(), ipId, afterId));
    }

    @PostMapping("/elements") @SaCheckPermission("nail:culture:edit")
    public R<ElementView> create(@Valid @RequestBody ElementInput input, @RequestHeader("X-Request-Id") String requestId) {
        return R.ok(content.create(TenantHelper.getTenantId(), operators.currentUserId(), input, requestId));
    }

    @GetMapping("/elements/{id}/versions") @SaCheckPermission("nail:culture:list")
    public R<List<RevisionView>> versions(@PathVariable Long id, @RequestParam(required=false) Integer beforeVersion) {
        return R.ok(content.versions(TenantHelper.getTenantId(), id, beforeVersion));
    }

    @PostMapping("/elements/{id}/versions") @SaCheckPermission("nail:culture:edit")
    public R<RevisionView> revise(@PathVariable Long id, @Valid @RequestBody RevisionInput input,
                                 @RequestHeader("X-Request-Id") String requestId) {
        return R.ok(content.revise(TenantHelper.getTenantId(), operators.currentUserId(), id, input, requestId));
    }

    @GetMapping("/element-versions/{id}") @SaCheckPermission("nail:culture:list")
    public R<RevisionView> get(@PathVariable Long id) { return R.ok(content.get(TenantHelper.getTenantId(), id)); }

    @PostMapping("/element-versions/{id}/submit") @SaCheckPermission("nail:culture:edit")
    public R<RevisionView> submit(@PathVariable Long id, @Valid @RequestBody VersionCommand input,
                                  @RequestHeader("X-Request-Id") String requestId) {
        return R.ok(content.submit(TenantHelper.getTenantId(), operators.currentUserId(), id, input, requestId));
    }

    @PostMapping("/element-versions/{id}/review") @SaCheckPermission("nail:culture:publish")
    public R<RevisionView> review(@PathVariable Long id, @Valid @RequestBody Review input,
                                  @RequestHeader("X-Request-Id") String requestId) {
        return R.ok(content.review(TenantHelper.getTenantId(), operators.currentUserId(), id, input, requestId));
    }

    @PostMapping("/element-versions/{id}/retire") @SaCheckPermission("nail:culture:publish")
    public R<RevisionView> retire(@PathVariable Long id, @Valid @RequestBody VersionCommand input,
                                  @RequestHeader("X-Request-Id") String requestId) {
        return R.ok(content.retire(TenantHelper.getTenantId(), operators.currentUserId(), id, input, requestId));
    }
}
