package org.ruoyi.nail.ordermessage.service;

import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.storage.ImageMagic;
import org.ruoyi.nail.shared.storage.PrivateObjectStore;
import org.springframework.stereotype.Component;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/**
 * 订单会话附件：只写私有 OSS，对象键形如
 * {@code nail/order-message/{tenantId}/{orderId}/{sha256}.{ext}}。
 *
 * <p><b>把 orderId 编进对象键是有意的设计</b>：发送消息时只要校验前缀，就能证明该附件是
 * 为这个订单上传的，因此不需要额外的"附件归属"表；读取时同样按前缀校验，
 * 客户端自始至终不需要（也无法）传入任意对象键，从根上避免跨单、跨域引用。
 *
 * <p>与售后举证存储（{@code AfterSaleEvidenceStorage}）是有意的双份实现：两者的归属校验规则不同
 * （一个按订单前缀、一个按日期目录 + 域前缀），共用一个基类会把两套安全边界搅在一起；
 * 对象读写已统一到 {@link PrivateObjectStore}，重复的只剩各自的前缀规则。
 */
@Component
public class OrderMessageAttachmentStorage {

    public static final String KEY_PREFIX = "nail/order-message/";
    public static final int MAX_BYTES = 5 * 1024 * 1024;
    /** 单条消息最多携带的附件数，防止把会话当网盘用。 */
    public static final int MAX_PER_MESSAGE = 3;

    /** 租户号会进入对象键，先约束字符集再拼接，避免路径穿越。 */
    private static final String TENANT_PATTERN = "[A-Za-z0-9_-]{1,20}";

    private final PrivateObjectStore objects;

    public OrderMessageAttachmentStorage(PrivateObjectStore objects) {
        this.objects = objects;
    }

    public record Stored(String fileKey, String mediaType, long sizeBytes, String sha256) {}

    /** 媒体类型只认魔数（见 {@link ImageMagic}）；声明的 Content-Type 只用来发现类型与内容明显不符的请求。 */
    public Stored upload(String tenantId, Long orderId, byte[] bytes, String declaredMediaType) {
        String prefix = orderPrefix(tenantId, orderId);
        if (bytes == null || bytes.length == 0 || bytes.length > MAX_BYTES) {
            throw invalid();
        }
        String mediaType = ImageMagic.detect(bytes);
        if (mediaType == null || ImageMagic.contradicts(mediaType, declaredMediaType)) {
            throw invalid();
        }
        String sha256 = sha256(bytes);
        String key = prefix + sha256 + "." + ImageMagic.extension(mediaType);
        objects.put(key, bytes, mediaType);
        return new Stored(key, mediaType, bytes.length, sha256);
    }

    public byte[] read(String fileKey) {
        requireSafeKey(fileKey);
        return objects.read(fileKey, MAX_BYTES);
    }

    /**
     * 校验客户端回传的键确实是为该租户该订单上传的。发送消息时必须对每个键调用，
     * 否则消费者可以把别的订单（甚至其他域）的对象键塞进消息里。
     */
    public void requireOwnedKey(String tenantId, Long orderId, String fileKey) {
        requireSafeKey(fileKey);
        if (!fileKey.startsWith(orderPrefix(tenantId, orderId))) {
            throw invalid();
        }
    }

    /** 批量校验并保持顺序，顺带做数量上限检查。 */
    public List<String> requireOwnedKeys(String tenantId, Long orderId, List<String> fileKeys) {
        if (fileKeys == null || fileKeys.isEmpty()) return List.of();
        if (fileKeys.size() > MAX_PER_MESSAGE) throw invalid();
        for (String fileKey : fileKeys) {
            requireOwnedKey(tenantId, orderId, fileKey);
        }
        return List.copyOf(fileKeys);
    }

    public static String orderPrefix(String tenantId, Long orderId) {
        if (tenantId == null || !tenantId.matches(TENANT_PATTERN) || orderId == null || orderId <= 0) {
            throw invalid();
        }
        return KEY_PREFIX + tenantId + "/" + orderId + "/";
    }

    private void requireSafeKey(String fileKey) {
        if (fileKey == null || !fileKey.startsWith(KEY_PREFIX) || fileKey.contains("..")) {
            throw invalid();
        }
    }

    private static NailBusinessException invalid() {
        return new NailBusinessException(NailErrorCode.ORDER_MESSAGE_INVALID);
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }
}