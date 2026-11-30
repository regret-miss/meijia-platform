package org.ruoyi.nail.experience;

import cn.dev33.satoken.annotation.SaIgnore;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.consumer.security.ConsumerSessions;
import org.ruoyi.common.ratelimiter.annotation.RateLimiter;
import org.ruoyi.common.ratelimiter.enums.LimitType;
import org.springframework.web.bind.annotation.*;
import static org.ruoyi.nail.experience.ExperienceTypes.*;

/** ConsumerWebConfiguration requires a consumer session for every /open/nail route. */
@SaIgnore @RestController @RequiredArgsConstructor @RequestMapping("/open/nail")
public class ConsumerExperienceController {
    private final ExperienceService service;
    private final org.springframework.beans.factory.ObjectProvider<ConsumerSessions> sessions;
    private Owner owner(){var p=sessions.getObject().current();return new Owner(p.tenantId(),p.consumerId(),p.sessionEpoch());}
    @GetMapping("/experience-3d-designs") public R<?> designs(){return R.ok(service.designs(owner()));}
    @GetMapping("/experience-3d-tasks") public R<?> list(){return R.ok(service.list(owner()));}
    @RateLimiter(time=60,count=10,limitType=LimitType.IP) @PostMapping("/experience-3d-tasks") public R<?> create(@RequestHeader("X-Request-Id") String key,@Valid @RequestBody Create input){return R.ok(service.create(owner(),key,input));}
    @GetMapping("/experience-3d-tasks/{id}") public R<?> get(@PathVariable String id){return R.ok(service.get(owner(),id));}
    @RateLimiter(time=60,count=3,limitType=LimitType.IP) @PostMapping("/experience-3d-tasks/{id}/retry") public R<?> retry(@PathVariable String id,@Valid @RequestBody Retry input){return R.ok(service.retry(owner(),id,input));}
    @GetMapping("/experience-3d-assets/{id}/viewer-manifest") public R<?> manifest(@PathVariable String id){return R.ok(service.manifest(owner(),id,false));}
    @RateLimiter(time=60,count=60,limitType=LimitType.IP) @PostMapping("/experience-3d-assets/{id}/events") public R<?> event(@PathVariable String id,@Valid @RequestBody Event input){service.event(owner(),id,input);return R.ok();}
}
