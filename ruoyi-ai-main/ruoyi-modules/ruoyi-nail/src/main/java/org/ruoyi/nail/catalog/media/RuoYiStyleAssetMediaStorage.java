package org.ruoyi.nail.catalog.media;

import lombok.extern.slf4j.Slf4j;
import org.ruoyi.common.oss.factory.OssFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;

/**
 * 款式与商品主图存储：优先写入 OSS/MinIO；当本地开发未启动 MinIO 导致 OSS 上传失败时，
 * 自动降级落盘至 {@code nail.media.upload-dir} 并通过 {@code /open/nail/media/{filename}} 提供访问。
 */
@Slf4j
@Component
public class RuoYiStyleAssetMediaStorage implements StyleAssetMediaStorage {
    private static final String LOCAL_PREFIX = "local:";

    private final Path uploadDir;
    private final String publicBaseUrl;

    public RuoYiStyleAssetMediaStorage(
        @Value("${nail.media.upload-dir:data/uploads/nail-mp}") String uploadDirPath,
        @Value("${nail.media.public-base-url:http://127.0.0.1:6039}") String publicBaseUrl) {
        this.uploadDir = Paths.get(uploadDirPath).toAbsolutePath().normalize();
        this.publicBaseUrl = publicBaseUrl == null ? "" : publicBaseUrl.replaceAll("/+$", "");
    }

    @Override
    public StoredStyleMedia store(String tenantId, Long assetId, ValidatedStyleImage image) {
        String baseKey = "tenant/" + tenantId + "/style-assets/" + assetId + "/";
        String originalKey = baseKey + "original" + image.extension();
        String thumbnailKey = baseKey + "thumbnail.jpg";
        try {
            OssFactory.instance().upload(new ByteArrayInputStream(image.originalBytes()), originalKey,
                (long) image.originalBytes().length, image.mimeType());
            try {
                OssFactory.instance().upload(new ByteArrayInputStream(image.thumbnailBytes()), thumbnailKey,
                    (long) image.thumbnailBytes().length, "image/jpeg");
            } catch (RuntimeException failure) {
                try {
                    OssFactory.instance().delete(originalKey);
                } catch (RuntimeException cleanupFailure) {
                    failure.addSuppressed(cleanupFailure);
                }
                throw failure;
            }
            return new StoredStyleMedia(originalKey, thumbnailKey);
        } catch (RuntimeException ossFailure) {
            log.warn("OSS/MinIO unavailable ({}), falling back to local media storage for style asset {}",
                ossFailure.getMessage(), assetId);
            return storeLocally(assetId, image);
        }
    }

    private StoredStyleMedia storeLocally(Long assetId, ValidatedStyleImage image) {
        try {
            Files.createDirectories(uploadDir);
            String origName = "style-" + assetId + "-orig" + image.extension();
            String thumbName = "style-" + assetId + "-thumb.jpg";
            Files.write(uploadDir.resolve(origName), image.originalBytes());
            Files.write(uploadDir.resolve(thumbName), image.thumbnailBytes());
            return new StoredStyleMedia(LOCAL_PREFIX + origName, LOCAL_PREFIX + thumbName);
        } catch (IOException ioEx) {
            throw new IllegalStateException("本地媒体落盘失败: " + ioEx.getMessage(), ioEx);
        }
    }

    @Override
    public String resolvePrivateUrl(String objectKey) {
        if (objectKey == null || objectKey.isBlank()) {
            return "";
        }
        if (objectKey.startsWith(LOCAL_PREFIX)) {
            String filename = objectKey.substring(LOCAL_PREFIX.length());
            return publicBaseUrl + "/open/nail/media/" + filename;
        }
        return OssFactory.instance().getPrivateUrl(objectKey, Duration.ofMinutes(10));
    }

    @Override
    public void delete(String objectKey) {
        if (objectKey == null || objectKey.isBlank()) {
            return;
        }
        if (objectKey.startsWith(LOCAL_PREFIX)) {
            String filename = objectKey.substring(LOCAL_PREFIX.length());
            if (filename.matches("[a-zA-Z0-9._-]+")) {
                try {
                    Files.deleteIfExists(uploadDir.resolve(filename).normalize());
                } catch (IOException ignored) {}
            }
            return;
        }
        OssFactory.instance().delete(objectKey);
    }
}
