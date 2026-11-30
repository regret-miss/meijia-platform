package org.ruoyi.nail.social.controller;

import cn.dev33.satoken.annotation.SaIgnore;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.security.ConsumerWebConfiguration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.concurrent.TimeUnit;

@SaIgnore
@RestController
@RequestMapping("/open/nail/media")
@ConditionalOnProperty(prefix = "nail.consumer", name = "enabled", havingValue = "true")
public class ConsumerMediaController {
    private static final long MAX_BYTES = 5L * 1024 * 1024;
    private static final Set<String> ALLOWED_EXT = Set.of("jpg", "jpeg", "png", "webp", "gif");

    private final Path uploadDir;
    private final List<Path> fallbackDirs;

    public ConsumerMediaController(
        @Value("${nail.media.upload-dir:data/uploads/nail-mp}") String uploadDirPath) {
        Path raw = Paths.get(uploadDirPath);
        this.uploadDir = raw.toAbsolutePath().normalize();
        List<Path> fallbacks = new ArrayList<>();
        if (!raw.isAbsolute()) {
            Path nested = Paths.get("ruoyi-ai-main").resolve(raw).toAbsolutePath().normalize();
            if (!nested.equals(this.uploadDir)) {
                fallbacks.add(nested);
            }
            Path parent = Paths.get("..").resolve(raw).toAbsolutePath().normalize();
            if (!parent.equals(this.uploadDir)) {
                fallbacks.add(parent);
            }
        }
        this.fallbackDirs = List.copyOf(fallbacks);
    }

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public R<Map<String, String>> upload(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @RequestParam("file") MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            return R.fail("上传文件不能为空");
        }
        if (file.getSize() > MAX_BYTES) {
            return R.fail("图片大小不能超过 5MB");
        }
        String original = file.getOriginalFilename() == null ? "img.jpg" : file.getOriginalFilename();
        int dot = original.lastIndexOf('.');
        String ext = dot >= 0 ? original.substring(dot + 1).toLowerCase(Locale.ROOT) : "jpg";
        if (!ALLOWED_EXT.contains(ext)) {
            ext = "jpg";
        }
        Files.createDirectories(uploadDir);
        String filename = UUID.randomUUID().toString().replace("-", "") + "." + ext;
        Path dest = uploadDir.resolve(filename).normalize();
        if (!dest.startsWith(uploadDir)) {
            return R.fail("非法文件路径");
        }
        file.transferTo(dest);
        return R.ok(Map.of(
            "filename", filename,
            "url", "/open/nail/media/" + filename
        ));
    }

    @GetMapping("/{filename}")
    public ResponseEntity<byte[]> serve(@PathVariable String filename) throws IOException {
        if (filename == null || !filename.matches("[a-zA-Z0-9._-]+")) {
            return ResponseEntity.badRequest().build();
        }
        Path file = resolveReadableFile(filename);
        if (file == null) {
            return ResponseEntity.notFound().build();
        }
        String lower = filename.toLowerCase(Locale.ROOT);
        MediaType mediaType = lower.endsWith(".png") ? MediaType.IMAGE_PNG
            : lower.endsWith(".gif") ? MediaType.IMAGE_GIF
            : lower.endsWith(".webp") ? MediaType.parseMediaType("image/webp")
            : MediaType.IMAGE_JPEG;
        return ResponseEntity.ok()
            .cacheControl(CacheControl.maxAge(1, TimeUnit.DAYS))
            .contentType(mediaType)
            .header("X-Content-Type-Options", "nosniff")
            .body(Files.readAllBytes(file));
    }

    private Path resolveReadableFile(String filename) {
        Path primary = uploadDir.resolve(filename).normalize();
        if (primary.startsWith(uploadDir) && Files.isRegularFile(primary)) {
            return primary;
        }
        for (Path dir : fallbackDirs) {
            Path candidate = dir.resolve(filename).normalize();
            if (candidate.startsWith(dir) && Files.isRegularFile(candidate)) {
                return candidate;
            }
        }
        return null;
    }
}
