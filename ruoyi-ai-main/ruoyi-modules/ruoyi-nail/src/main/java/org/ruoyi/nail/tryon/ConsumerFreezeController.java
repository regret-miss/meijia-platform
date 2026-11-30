package org.ruoyi.nail.tryon;

import cn.dev33.satoken.annotation.SaIgnore;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.ratelimiter.annotation.RateLimiter;
import org.ruoyi.common.ratelimiter.enums.LimitType;
import org.ruoyi.nail.consumer.security.ConsumerSessions;
import org.ruoyi.nail.handprofile.HandPhotoImage;
import org.ruoyi.nail.shared.exception.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;

/** 消费者会话守卫覆盖全部/open/nail；未开精修时返回可恢复业务错误。 */
@SaIgnore
@RestController
@RequiredArgsConstructor
@RequestMapping("/open/nail/tryon/freeze-tasks")
public class ConsumerFreezeController {
    private final ObjectProvider<FreezeService> services;
    private final ObjectProvider<ConsumerSessions> sessions;
    private FreezeService service(){var service=services.getIfAvailable();if(service==null)throw new NailBusinessException(NailErrorCode.TRYON_FREEZE_DISABLED);return service;}
    @RateLimiter(time=60,count=10,limitType=LimitType.IP)
    @PostMapping(consumes="multipart/form-data")
    public R<?> create(@RequestHeader("X-Request-Id")String key,@RequestParam String assetId,@RequestParam boolean confirmed,@RequestPart("frame")MultipartFile frame) throws IOException {
        if(frame.isEmpty()||frame.getSize()>HandPhotoImage.MAX_BYTES)throw new NailBusinessException(NailErrorCode.TRYON_FREEZE_INPUT_INVALID);
        return R.ok(service().create(sessions.getObject().current(),key,assetId,confirmed,frame.getBytes(),frame.getContentType()));
    }
    @GetMapping("/{id}")
    public R<?> get(@PathVariable String id){return R.ok(service().get(sessions.getObject().current(),id));}
}
