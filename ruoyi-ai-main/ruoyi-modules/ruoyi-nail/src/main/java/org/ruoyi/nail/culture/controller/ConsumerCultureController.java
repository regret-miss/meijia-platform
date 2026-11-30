package org.ruoyi.nail.culture.controller;

import cn.dev33.satoken.annotation.SaIgnore;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.culture.service.CulturePublicCatalog;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import static org.ruoyi.nail.culture.service.CultureContentTypes.*;

@SaIgnore
@RestController
@RequestMapping("/open/nail/culture")
@RequiredArgsConstructor
@ConditionalOnProperty(prefix="nail.consumer", name="enabled", havingValue="true")
public class ConsumerCultureController {
    private final CulturePublicCatalog catalog;

    @GetMapping("/elements")
    public ResponseEntity<R<CatalogPage>> list(@RequestParam String siteKey, @RequestParam(defaultValue="0") Long afterId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(R.ok(catalog.list(siteKey, afterId)));
    }
    @GetMapping("/elements/{id}")
    public ResponseEntity<R<PublicCard>> get(@PathVariable Long id, @RequestParam String siteKey) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(R.ok(catalog.get(siteKey, id)));
    }
    @GetMapping("/elements/{id}/image")
    public ResponseEntity<byte[]> image(@PathVariable Long id, @RequestParam String siteKey) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_JPEG)
            .header("X-Content-Type-Options", "nosniff").body(catalog.image(siteKey, id));
    }
}
