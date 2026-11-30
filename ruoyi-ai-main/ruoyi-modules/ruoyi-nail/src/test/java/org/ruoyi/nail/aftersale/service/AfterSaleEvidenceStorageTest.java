package org.ruoyi.nail.aftersale.service;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.testsupport.InMemoryPrivateObjectStore;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 售后举证存储的单元测试：这个类此前没有任何覆盖，而它承载的是消费者上传的隐私图片。
 * 对象读写走内存存储，所以"上传→读回同一份字节"这条路径是真的被执行了，不是只测校验分支。
 */
@Tag("dev")
class AfterSaleEvidenceStorageTest {

    private static final String TENANT = "tenant-a";

    private final InMemoryPrivateObjectStore store = new InMemoryPrivateObjectStore();
    private final AfterSaleEvidenceStorage storage = new AfterSaleEvidenceStorage(store);

    @Test
    void uploadThenReadReturnsTheSameBytesUnderTheAfterSaleDomainPrefix() throws Exception {
        byte[] png = png();

        var stored = storage.upload(TENANT, png, "application/octet-stream");

        assertEquals("image/png", stored.mediaType());
        assertEquals(png.length, stored.sizeBytes());
        assertEquals(64, stored.sha256().length());
        assertTrue(stored.fileKey().startsWith("nail/aftersale/" + TENANT + "/"), stored.fileKey());
        assertTrue(stored.fileKey().endsWith(".png"), stored.fileKey());
        assertEquals("image/png", store.mediaType(stored.fileKey()));
        assertArrayEquals(png, storage.read(stored.fileKey()));
    }

    @Test
    void readRefusesKeysOutsideTheAfterSaleDomain() {
        // 其他域的对象键不能通过售后读取路径被取走，路径穿越同样直接拒绝。
        assertThrows(NailBusinessException.class, () -> storage.read("nail/order-message/tenant-a/1/abc.png"));
        assertThrows(NailBusinessException.class, () -> storage.read("nail/aftersale/../nail/order-message/a/1/x.png"));
        assertThrows(NailBusinessException.class, () -> storage.read(null));
    }

    @Test
    void nonImageOrContradictingUploadIsRejectedBeforeWritingAnything() throws Exception {
        byte[] png = png();

        assertEquals("NAIL_AFTERSALE_INPUT_INVALID", errorCode(() -> storage.upload(TENANT, "not an image".getBytes(), "image/png")));
        assertEquals("NAIL_AFTERSALE_INPUT_INVALID", errorCode(() -> storage.upload(TENANT, png, "image/jpeg")));
        assertEquals("NAIL_AFTERSALE_INPUT_INVALID", errorCode(() -> storage.upload(TENANT, new byte[0], null)));
        assertEquals("NAIL_AFTERSALE_INPUT_INVALID", errorCode(() -> storage.upload(TENANT, new byte[6 * 1024 * 1024], "image/png")));
        assertEquals(0, store.size(), "被拒的上传不得在对象存储里留下任何东西");
    }

    private static String errorCode(ThrowingCall call) {
        return assertThrows(NailBusinessException.class, call::run).getErrorCode().getCode();
    }

    private interface ThrowingCall {
        void run() throws Exception;
    }

    private static byte[] png() throws Exception {
        var image = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
        var output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        return output.toByteArray();
    }
}