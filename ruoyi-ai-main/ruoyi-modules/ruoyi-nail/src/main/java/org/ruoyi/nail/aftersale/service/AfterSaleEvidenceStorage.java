package org.ruoyi.nail.aftersale.service;

import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.storage.ImageMagic;
import org.ruoyi.nail.shared.storage.PrivateObjectStore;
import org.springframework.stereotype.Component;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;

/**
 * Consumer after-sale evidence files in private OSS. fileKey is the object key itself and is
 * namespaced under nail/aftersale/ so admin download can refuse keys from other domains.
 *
 * <p>对象读写走 {@link PrivateObjectStore} 接缝，因此"上传→按序读回"这条真实路径可以在测试里覆盖，
 * 不必依赖真实 OSS 配置。
 */
@Component
public class AfterSaleEvidenceStorage {

    public static final String KEY_PREFIX = "nail/aftersale/";
    public static final int MAX_BYTES = 5 * 1024 * 1024;

    private final PrivateObjectStore objects;

    public AfterSaleEvidenceStorage(PrivateObjectStore objects) {
        this.objects = objects;
    }

    public record Stored(String fileKey, String mediaType, long sizeBytes, String sha256) {}

    /** 媒体类型只认魔数（见 {@link ImageMagic}）；声明的 Content-Type 只用来发现类型与内容明显不符的请求。 */
    public Stored upload(String tenantId, byte[] bytes, String declaredMediaType) {
        if (bytes == null || bytes.length == 0 || bytes.length > MAX_BYTES) {
            throw invalid();
        }
        String mediaType = ImageMagic.detect(bytes);
        if (mediaType == null || ImageMagic.contradicts(mediaType, declaredMediaType)) {
            throw invalid();
        }
        String sha256 = sha256(bytes);
        String day = LocalDate.now(ZoneOffset.UTC).format(DateTimeFormatter.BASIC_ISO_DATE);
        String key = KEY_PREFIX + tenantId + "/" + day + "/" + sha256 + "." + ImageMagic.extension(mediaType);
        objects.put(key, bytes, mediaType);
        return new Stored(key, mediaType, bytes.length, sha256);
    }

    public byte[] read(String fileKey) {
        if (fileKey == null || !fileKey.startsWith(KEY_PREFIX) || fileKey.contains("..")) {
            throw invalid();
        }
        return objects.read(fileKey, MAX_BYTES);
    }

    private static NailBusinessException invalid() {
        return new NailBusinessException(NailErrorCode.AFTERSALE_INPUT_INVALID);
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }
}