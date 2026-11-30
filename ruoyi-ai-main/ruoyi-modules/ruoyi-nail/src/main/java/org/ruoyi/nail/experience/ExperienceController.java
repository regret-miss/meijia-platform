package org.ruoyi.nail.experience;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.shared.NailConstants;
import org.ruoyi.nail.shared.security.*;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import java.util.*;
import static org.ruoyi.nail.experience.ExperienceTypes.*;

@Validated @RestController @RequiredArgsConstructor @RequestMapping("/nail/experience-3d")
public class ExperienceController {
    private final ExperienceService service;
    private final ExperienceRepository repo;
    private final TenantFeatureGuard guard;
    private final NailOperatorProvider operator;
    private Owner owner(){return new Owner(guard.requireFeature(NailConstants.FEATURE_CREATION),null);}
    @SaCheckPermission("nail:experience:list") @GetMapping("/designs") public R<?> designs(){return R.ok(service.designs(owner()));}
    @SaCheckPermission("nail:experience:list") @GetMapping("/tasks") public R<?> list(){return R.ok(service.list(owner()));}
    @SaCheckPermission("nail:experience:create") @PostMapping("/tasks") public R<?> create(@RequestHeader("X-Request-Id") String requestId,@Valid @RequestBody Create input){return R.ok(service.create(owner(),requestId,input));}
    @SaCheckPermission("nail:experience:list") @GetMapping("/tasks/{id}") public R<?> get(@PathVariable String id){return R.ok(service.get(owner(),id));}
    @SaCheckPermission("nail:experience:create") @PostMapping("/tasks/{id}/retry") public R<?> retry(@PathVariable String id,@Valid @RequestBody Retry input){return R.ok(service.retry(owner(),id,input));}
    @SaCheckPermission("nail:experience:list") @GetMapping("/assets/{id}/viewer-manifest") public R<?> manifest(@PathVariable String id){return R.ok(service.manifest(owner(),id,false));}
    @SaCheckPermission("nail:experience:review") @GetMapping("/assets/{id}/review-manifest") public R<?> preview(@PathVariable String id){return R.ok(service.manifest(owner(),id,true));}
    @SaCheckPermission("nail:experience:review") @GetMapping("/tasks/{id}/assets") public R<?> assets(@PathVariable String id){Owner o=owner();service.requireTask(o,id);return R.ok(repo.assets(o.tenantId(),id).stream().map(a->Map.of("assetId",a.id(),"assetType",a.assetType(),"reviewStatus",a.reviewStatus())).toList());}
    @SaCheckPermission("nail:experience:review") @PostMapping("/assets/{id}/review") public R<?> review(@PathVariable String id,@Valid @RequestBody Review input){service.review(owner(),id,input,operator.currentUserId());return R.ok();}
    @SaCheckPermission("nail:experience:list") @GetMapping("/tasks/{id}/audit") public R<?> audit(@PathVariable String id){Owner o=owner();service.requireTask(o,id);return R.ok(repo.audit(o.tenantId(),id));}
    @SaCheckPermission("nail:experience:list") @GetMapping("/statistics") public R<?> stats(@RequestParam(defaultValue="7") @Min(1) @Max(31) int days){return R.ok(repo.stats(owner().tenantId(),days));}
    @SaCheckPermission("nail:experience:create") @PostMapping("/designs/{id}/customers/{consumer}") public R<?> grant(@PathVariable Long id,@PathVariable Long consumer){service.grant(owner(),id,consumer);return R.ok();}
}
