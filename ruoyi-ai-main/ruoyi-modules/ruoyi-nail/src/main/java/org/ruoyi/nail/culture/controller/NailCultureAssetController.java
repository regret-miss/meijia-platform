package org.ruoyi.nail.culture.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.culture.service.CultureAssetService;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import java.util.List;
import static org.ruoyi.nail.culture.service.CultureContentTypes.*;

@RestController
@RequestMapping("/nail/culture/assets")
@RequiredArgsConstructor
public class NailCultureAssetController {
    private final CultureAssetService assets;
    private final NailOperatorProvider operators;

    @GetMapping @SaCheckPermission("nail:culture:list")
    public R<List<AssetView>> list(@RequestParam Long ipId, @RequestParam(defaultValue="0") Long afterId) {
        return R.ok(assets.list(TenantHelper.getTenantId(), ipId, afterId));
    }

    @PostMapping(consumes=MediaType.MULTIPART_FORM_DATA_VALUE) @SaCheckPermission("nail:culture:asset-upload")
    public R<AssetView> upload(@RequestParam Long ipId, @RequestParam AssetKind kind, @RequestPart MultipartFile file,
                               @RequestHeader("X-Request-Id") String requestId) throws IOException {
        if (file.isEmpty() || file.getSize() > CultureAssetService.MAX_BYTES) {
            throw new NailBusinessException(NailErrorCode.CULTURE_INPUT_INVALID);
        }
        // Bound the read independently of client-supplied metadata.
        try (var input = file.getInputStream()) {
            return R.ok(assets.upload(TenantHelper.getTenantId(), operators.currentUserId(), ipId, kind,
                input.readNBytes(CultureAssetService.MAX_BYTES + 1), file.getContentType(), requestId));
        }
    }

    @PostMapping("/{id}/review") @SaCheckPermission("nail:culture:asset-review")
    public R<AssetView> review(@PathVariable Long id, @Valid @RequestBody AssetReview input,
                              @RequestHeader("X-Request-Id") String requestId) {
        return R.ok(assets.review(TenantHelper.getTenantId(), operators.currentUserId(), id, input, requestId));
    }

    @GetMapping("/{id}/original") @SaCheckPermission("nail:culture:original-read")
    public ResponseEntity<byte[]> original(@PathVariable Long id, @RequestHeader("X-Request-Id") String requestId) {
        var download = assets.downloadOriginal(TenantHelper.getTenantId(), operators.currentUserId(), id, requestId);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_OCTET_STREAM)
            .header("X-Content-Type-Options", "nosniff").header("Content-Security-Policy", "sandbox")
            .header("Content-Disposition", "attachment; filename=culture-original-" + id + ".bin").body(download.bytes());
    }
}
