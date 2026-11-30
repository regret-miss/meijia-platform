package org.ruoyi.nail.handprofile;

import cn.dev33.satoken.annotation.SaIgnore;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.security.ConsumerWebConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import static org.ruoyi.nail.handprofile.HandProfileTypes.*;

@SaIgnore @RestController @RequestMapping("/open/nail") @RequiredArgsConstructor
@ConditionalOnProperty(prefix="nail.consumer",name="enabled",havingValue="true")
public class ConsumerHandProfileController {
    private final HandProfileService profiles;
    private final HandPhotoService photos;
    @PostMapping("/hand-profiles")
    public R<ProfileView> create(@RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal owner,@RequestHeader("X-Request-Id") String request){return R.ok(profiles.create(owner,request));}
    @GetMapping("/hand-profiles/current")
    public R<ProfileView> current(@RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal owner){return R.ok(profiles.current(owner));}
    @PostMapping("/hand-profiles/{id}/photos")
    public R<ProfileView> photo(@PathVariable Long id,@RequestParam Side side,@RequestParam int version,@RequestPart MultipartFile file,
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal owner,@RequestHeader("X-Request-Id") String request) throws IOException {
        if(file.isEmpty()||file.getSize()>HandPhotoImage.MAX_BYTES)HandProfileSupport.invalid();
        try(var input=file.getInputStream()){return R.ok(photos.upload(owner,id,side,version,input.readNBytes(HandPhotoImage.MAX_BYTES+1),file.getContentType(),request));}
    }
    @DeleteMapping("/hand-profiles/{id}/photos/{side}")
    public R<ProfileView> delete(@PathVariable Long id,@PathVariable Side side,@Valid @RequestBody VersionCommand input,
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal owner,@RequestHeader("X-Request-Id") String request){return R.ok(photos.delete(owner,id,side,input.version(),request));}
    @GetMapping("/hand-photos/{id}")
    public ResponseEntity<byte[]> image(@PathVariable Long id,@RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal owner,
        @RequestAttribute(ConsumerWebConfiguration.REQUEST_ID_ATTRIBUTE) String request){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_JPEG).header("X-Content-Type-Options","nosniff").body(photos.read(owner,id,request));}
    @PostMapping("/hand-profiles/{id}/measurements")
    public R<ProfileView> measurement(@PathVariable Long id,@Valid @RequestBody MeasurementInput input,
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal owner,@RequestHeader("X-Request-Id") String request){return R.ok(profiles.submitMeasurement(owner,id,input,request));}
    @PostMapping("/hand-profiles/{id}/submit")
    public R<ProfileView> submit(@PathVariable Long id,@Valid @RequestBody VersionCommand input,
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal owner,@RequestHeader("X-Request-Id") String request){return R.ok(profiles.submit(owner,id,input,request));}
    @GetMapping("/hand-profile-versions/{id}")
    public R<VersionView> version(@PathVariable Long id,@RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal owner){return R.ok(profiles.version(owner,id));}
    @PostMapping("/hand-profile-versions/{id}/confirm")
    public R<VersionView> confirm(@PathVariable Long id,@Valid @RequestBody VersionCommand input,
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal owner,@RequestHeader("X-Request-Id") String request){return R.ok(profiles.confirm(owner,id,input,request));}
}
