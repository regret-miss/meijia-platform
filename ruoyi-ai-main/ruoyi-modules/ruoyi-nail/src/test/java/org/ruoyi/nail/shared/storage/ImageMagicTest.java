package org.ruoyi.nail.shared.storage;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 附件媒体类型必须由字节内容决定：客户端声明值可伪造，且 uni.uploadFile 可能发 octet-stream。 */
@Tag("dev")
class ImageMagicTest {

    @Test
    void detectsRealImagesByMagicBytes() throws Exception {
        assertEquals(ImageMagic.JPEG, ImageMagic.detect(jpeg()));
        assertEquals(ImageMagic.PNG, ImageMagic.detect(png()));
    }

    @Test
    void detectsByMagicEvenWhenClientDeclaresNothingUseful() throws Exception {
        // 只声明 octet-stream（或干脆不声明）时按内容判定，不能因此拒绝正常图片。
        assertEquals(ImageMagic.JPEG, ImageMagic.detect(jpeg()));
        assertFalse(ImageMagic.contradicts(ImageMagic.JPEG, "application/octet-stream"));
        assertFalse(ImageMagic.contradicts(ImageMagic.JPEG, null));
    }

    @Test
    void detectsAnotherImageTypeAsContradiction() throws Exception {
        assertTrue(ImageMagic.contradicts(ImageMagic.PNG, "image/jpeg"));
        assertTrue(ImageMagic.contradicts(ImageMagic.PNG, "IMAGE/JPEG"));
        assertFalse(ImageMagic.contradicts(ImageMagic.PNG, "image/png"));
    }

    @Test
    void rejectsNonImageAndTruncatedHeaders() {
        assertNull(ImageMagic.detect(null));
        assertNull(ImageMagic.detect(new byte[0]));
        assertNull(ImageMagic.detect("not an image".getBytes()));
        assertNull(ImageMagic.detect(new byte[] {(byte) 0xff, (byte) 0xd8}));
        assertNull(ImageMagic.detect(new byte[] {(byte) 0x89, 0x50, 0x4e}));
        // 只带 PNG 头部一小段的截断文件不算图片。
        assertNull(ImageMagic.detect(new byte[] {(byte) 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a}));
    }

    @Test
    void extensionFollowsDetectedType() {
        assertEquals("jpg", ImageMagic.extension(ImageMagic.JPEG));
        assertEquals("png", ImageMagic.extension(ImageMagic.PNG));
    }

    private static byte[] jpeg() throws Exception {
        BufferedImage image = new BufferedImage(32, 32, BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D graphics = image.createGraphics();
        graphics.setColor(new Color(20, 160, 200));
        graphics.fillRect(0, 0, 32, 32);
        graphics.dispose();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, "jpeg", output);
        return output.toByteArray();
    }

    private static byte[] png() throws Exception {
        BufferedImage image = new BufferedImage(32, 32, BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D graphics = image.createGraphics();
        graphics.setColor(new Color(200, 60, 90));
        graphics.fillRect(0, 0, 32, 32);
        graphics.dispose();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        return output.toByteArray();
    }
}