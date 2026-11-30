package org.ruoyi.nail.measure;

import cn.dev33.satoken.annotation.SaIgnore;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.ratelimiter.annotation.RateLimiter;
import org.ruoyi.common.ratelimiter.enums.LimitType;
import org.ruoyi.nail.consumer.security.ConsumerSessions;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.*;

import static org.ruoyi.nail.measure.MeasureTypes.*;

/**
 * 消费者测量 API（方案 §5.3）。挂在 /open/nail 下，鉴权/幂等/X-Request-Id 由
 * ConsumerWebConfiguration 统一把关；照片复用手部档案的上传与隐私生命周期。
 */
@SaIgnore
@RestController
@RequiredArgsConstructor
@RequestMapping("/open/nail")
public class ConsumerMeasureController {
    private final MeasureService service;
    private final ObjectProvider<ConsumerSessions> sessions;

    private Owner owner() {
        var principal = sessions.getObject().current();
        return new Owner(principal.tenantId(), principal.consumerId(), principal.sessionEpoch());
    }

    /** 创建测量任务（异步）：轮询 GET /tryon/measure/{id} 取结果。 */
    @RateLimiter(time = 60, count = 10, limitType = LimitType.IP)
    @PostMapping("/tryon/measure")
    public R<?> create(@RequestHeader("X-Request-Id") String key, @Valid @RequestBody Create input) {
        return R.ok(service.create(owner(), key, input));
    }

    @GetMapping("/tryon/measure/{id}")
    public R<?> get(@PathVariable String id) {
        return R.ok(service.get(owner(), id));
    }

    /** 确认：advisory → 用户确认态；确认记录带 X-Request-Id 幂等（本接口不写订单）。 */
    @RateLimiter(time = 60, count = 20, limitType = LimitType.IP)
    @PostMapping("/tryon/measure/confirm")
    public R<?> confirm(@RequestHeader("X-Request-Id") String key, @Valid @RequestBody Confirm input) {
        return R.ok(service.confirm(owner(), key, input));
    }
}
