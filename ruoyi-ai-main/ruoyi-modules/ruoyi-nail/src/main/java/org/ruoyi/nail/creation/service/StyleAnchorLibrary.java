package org.ruoyi.nail.creation.service;

import lombok.extern.slf4j.Slf4j;
import org.ruoyi.nail.creation.config.CreationProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;

/**
 * Phase 2 小红书实拍手姿与自然光影母版库（甲型 × 氛围矩阵）：
 * 按「甲型档位（short / almond / coffin）× 拍摄氛围（quiet_luxury / korean_clear / sweet_cool）」
 * 精准匹配纯裸素甲实拍手部构图锚点，杜绝“选短方圆却被长杏仁母版拉偏”的问题。
 */
@Slf4j
@Component
public class StyleAnchorLibrary {

    private static final long MAX_ANCHOR_BYTES = 8L * 1024 * 1024;
    private static final List<String> EXTENSIONS = List.of(".jpg", ".jpeg", ".png", ".webp");

    private final CreationProperties properties;

    public StyleAnchorLibrary(CreationProperties properties) {
        this.properties = properties;
    }

    public Optional<String> resolveAnchorDataUri(String designStyle, String skinTone) {
        return resolveAnchorDataUri(null, designStyle, skinTone);
    }

    public Optional<String> resolveAnchorDataUri(String nailShape, String designStyle, String skinTone) {
        CreationProperties.StyleAnchor cfg = properties.getStyleAnchor();
        if (cfg == null || !cfg.isEnabled() || !StringUtils.hasText(cfg.getDir())) {
            return Optional.empty();
        }
        Path dir = Paths.get(cfg.getDir().trim()).toAbsolutePath().normalize();
        if (!Files.isDirectory(dir)) {
            return Optional.empty();
        }
        String shapeBucket = resolveShapeBucket(nailShape);
        String styleKey = normalizeStyleAnchorKey(designStyle);

        List<String> candidates = new ArrayList<>();
        // 1. 最精确匹配：甲型档位 + 氛围风格（如 short_korean_clear.jpg / coffin_sweet_cool.jpg）
        if (StringUtils.hasText(shapeBucket) && StringUtils.hasText(styleKey)) {
            candidates.add(shapeBucket + "_" + styleKey);
        }
        // 2. 同甲型档位默认母版（如 short_default.jpg / coffin_default.jpg），避免被不同甲型拉偏
        if (StringUtils.hasText(shapeBucket)) {
            candidates.add(shapeBucket + "_default");
        }
        // 3. 按风格回退（almond 兼容原有命名：korean_clear.jpg / quiet_luxury.jpg / sweet_cool.jpg）
        if (StringUtils.hasText(styleKey)) {
            candidates.add(styleKey);
            candidates.add("on_hand_" + styleKey);
        }
        // 4. 全局默认兜底
        candidates.add("default");
        candidates.add("on_hand_default");

        for (String stem : candidates) {
            for (String ext : EXTENSIONS) {
                Path file = dir.resolve(stem + ext).normalize();
                if (file.startsWith(dir) && Files.isRegularFile(file)) {
                    Optional<String> encoded = encodeFile(file);
                    if (encoded.isPresent()) {
                        return encoded;
                    }
                }
            }
        }
        return Optional.empty();
    }

    public static String resolveShapeBucket(String nailShape) {
        if (!StringUtils.hasText(nailShape)) {
            return "almond";
        }
        String upper = nailShape.trim().toUpperCase(Locale.ROOT);
        if (Set.of("SHORT_SQUOVAL", "SHORT_ALMOND", "ROUND", "SQUARE").contains(upper)
            || nailShape.contains("短") || nailShape.contains("圆") || nailShape.contains("方")) {
            return "short";
        }
        if (Set.of("COFFIN", "STILETTO", "LIPSTICK").contains(upper)
            || nailShape.contains("芭蕾") || nailShape.contains("梯") || nailShape.contains("尖")) {
            return "coffin";
        }
        return "almond";
    }

    private static String normalizeStyleAnchorKey(String designStyle) {
        if (!StringUtils.hasText(designStyle)) {
            return "";
        }
        String lower = designStyle.trim().toLowerCase(Locale.ROOT);
        if (Set.of("sweet_cool", "y2k", "futuristic").contains(lower)) {
            return "sweet_cool";
        }
        if (Set.of("korean_clear", "romantic", "coquette", "dopamine", "minimalist").contains(lower)) {
            return "korean_clear";
        }
        if (Set.of("quiet_luxury", "old_money", "morandi", "runway").contains(lower)) {
            return "quiet_luxury";
        }
        return lower;
    }

    public static Optional<String> encodeFile(Path file) {
        try {
            long size = Files.size(file);
            if (size <= 0 || size > MAX_ANCHOR_BYTES) {
                return Optional.empty();
            }
            byte[] bytes = Files.readAllBytes(file);
            String mime = detectMime(bytes, file.getFileName().toString());
            if (mime == null) {
                return Optional.empty();
            }
            return Optional.of("data:" + mime + ";base64," + Base64.getEncoder().encodeToString(bytes));
        } catch (Exception ex) {
            log.debug("Failed to load style anchor {}: {}", file, ex.getMessage());
            return Optional.empty();
        }
    }

    private static String detectMime(byte[] bytes, String filename) {
        if (bytes.length >= 8
            && (bytes[0] & 0xFF) == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4E && bytes[3] == 0x47) {
            return "image/png";
        }
        if (bytes.length >= 3 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8) {
            return "image/jpeg";
        }
        if (bytes.length >= 12
            && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
            && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') {
            return "image/webp";
        }
        String lower = filename.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".webp")) return "image/webp";
        return null;
    }
}
