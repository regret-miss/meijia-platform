package org.ruoyi.nail.catalog.media;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Tag("dev")
class StyleImageValidatorTest {

    private final StyleImageValidator validator = new StyleImageValidator();

    @Test
    void validPngProducesIntegrityMetadataAndJpegThumbnail() throws Exception {
        byte[] source = png(1024, 512);

        ValidatedStyleImage image = validator.validate(source, "image/png");

        assertEquals("image/png", image.mimeType());
        assertEquals(".png", image.extension());
        assertEquals(1024, image.width());
        assertEquals(512, image.height());
        assertEquals(64, image.sha256().length());
        assertFalse(image.thumbnailBytes().length == 0);
        BufferedImage thumbnail = ImageIO.read(new java.io.ByteArrayInputStream(image.thumbnailBytes()));
        assertEquals(512, thumbnail.getWidth());
        assertEquals(256, thumbnail.getHeight());
    }

    @Test
    void declaredMimeMustMatchFileMagic() throws Exception {
        NailBusinessException error = assertThrows(NailBusinessException.class,
            () -> validator.validate(png(256, 256), "image/jpeg"));

        assertEquals(NailErrorCode.STYLE_ASSET_INPUT_INVALID, error.getErrorCode());
    }

    /** 客户端没填类型（或填了通用类型）不能算作攻击：手部照片上传走的就是 uni.uploadFile。 */
    @Test
    void absentOrGenericDeclaredMimeIsAccepted() throws Exception {
        byte[] source = png(256, 256);

        assertEquals("image/png", validator.validate(source, "application/octet-stream").mimeType());
        assertEquals("image/png", validator.validate(source, null).mimeType());
        assertEquals("image/png", validator.validate(source, "").mimeType());
        assertEquals("image/png", validator.validate(source, "IMAGE/PNG").mimeType());
    }

    @Test
    void dimensionsBelowMinimumAreRejected() throws Exception {
        NailBusinessException error = assertThrows(NailBusinessException.class,
            () -> validator.validate(png(64, 256), "image/png"));

        assertEquals(NailErrorCode.STYLE_ASSET_INPUT_INVALID, error.getErrorCode());
    }

    private static byte[] png(int width, int height) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D graphics = image.createGraphics();
        graphics.setColor(new Color(180, 30, 90));
        graphics.fillRect(0, 0, width, height);
        graphics.dispose();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        return output.toByteArray();
    }
}
