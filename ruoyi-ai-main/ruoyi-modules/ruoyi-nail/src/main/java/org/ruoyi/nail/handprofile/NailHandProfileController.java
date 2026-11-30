package org.ruoyi.nail.handprofile;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;
import java.util.List;
import static org.ruoyi.nail.handprofile.HandProfileTypes.*;

@RestController @RequestMapping("/nail/hand-profiles") @RequiredArgsConstructor
@ConditionalOnProperty(prefix="nail.consumer",name="enabled",havingValue="true")
public class NailHandProfileController {
    private final HandProfileReviewService reviews;
    private final HandPhotoService photos;
    private final NailOperatorProvider operators;
    @GetMapping("/review-queue") @SaCheckPermission("nail:hand-profile:list")
    public R<List<HandProfileReviewService.QueueItem>> queue(@RequestParam(defaultValue="0") Long afterId){return R.ok(reviews.queue(TenantHelper.getTenantId(),afterId));}
    @GetMapping("/{id}") @SaCheckPermission("nail:hand-profile:review")
    public R<ProfileView> get(@PathVariable Long id,@RequestHeader("X-Request-Id") String request){return R.ok(reviews.get(TenantHelper.getTenantId(),operators.currentUserId(),id,request));}
    @PostMapping("/{id}/calibrations") @SaCheckPermission("nail:hand-profile:review")
    public R<ProfileView> review(@PathVariable Long id,@Valid @RequestBody CalibrationInput input,@RequestHeader("X-Request-Id") String request){return R.ok(reviews.calibrate(TenantHelper.getTenantId(),operators.currentUserId(),id,input,request));}
    @PostMapping("/{id}/measurements") @SaCheckPermission("nail:hand-profile:measure")
    public R<ProfileView> measure(@PathVariable Long id,@Valid @RequestBody MeasurementInput input,@RequestHeader("X-Request-Id") String request){return R.ok(reviews.measure(TenantHelper.getTenantId(),operators.currentUserId(),id,input,request));}
    @GetMapping("/photos/{id}") @SaCheckPermission("nail:hand-profile:photo-read")
    public ResponseEntity<byte[]> image(@PathVariable Long id,@RequestHeader("X-Request-Id") String request){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_JPEG).header("X-Content-Type-Options","nosniff").body(photos.readForReview(TenantHelper.getTenantId(),operators.currentUserId(),id,request));}
}
