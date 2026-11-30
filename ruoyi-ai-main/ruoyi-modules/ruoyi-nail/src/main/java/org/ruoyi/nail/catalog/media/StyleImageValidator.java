package org.ruoyi.nail.catalog.media;

import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.storage.ImageMagic;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Iterator;

@Component
public class StyleImageValidator {

    static final int MAX_FILE_BYTES = 10 * 1024 * 1024;
    static final int MIN_DIMENSION = 128;
    static final int MAX_DIMENSION = 8192;
    static final long MAX_PIXELS = 40_000_000L;
    static final int THUMBNAIL_BOUND = 512;

    public ValidatedStyleImage validate(byte[] bytes, String declaredContentType) {
        if (bytes == null || bytes.length == 0) {
            throw invalid("请选择要上传的图片");
        }
        if (bytes.length > MAX_FILE_BYTES) {
            throw invalid("图片大小不能超过10MB");
        }
        ImageFormat format = detectFormat(bytes);
        // 只拒绝"声明成另一种图片、内容却不是"的请求：客户端在部分端会把 part 的 Content-Type
        // 固定成 application/octet-stream（uni.uploadFile），把"没填类型"当攻击会把正常照片挡在门外。
        if (ImageMagic.contradicts(format.mimeType(), declaredContentType)) {
            throw invalid("文件内容与MIME类型不一致");
        }
        try (ImageInputStream stream = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            if (stream == null) {
                throw invalid("无法读取图片内容");
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) {
                throw invalid("不支持的图片格式");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(stream, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                validateDimensions(width, height);
                BufferedImage original = reader.read(0);
                if (original == null) {
                    throw invalid("图片内容已损坏");
                }
                return new ValidatedStyleImage(bytes, thumbnail(original), format.mimeType, format.extension,
                    width, height, sha256(bytes));
            } finally {
                reader.dispose();
            }
        } catch (IOException failure) {
            throw invalid("图片内容已损坏");
        }
    }

    private static ImageFormat detectFormat(byte[] bytes) {
        if (bytes.length >= 8
            && (bytes[0] & 0xff) == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4e && bytes[3] == 0x47
            && bytes[4] == 0x0d && bytes[5] == 0x0a && bytes[6] == 0x1a && bytes[7] == 0x0a) {
            return new ImageFormat("image/png", ".png");
        }
        if (bytes.length >= 3 && (bytes[0] & 0xff) == 0xff && (bytes[1] & 0xff) == 0xd8
            && (bytes[2] & 0xff) == 0xff) {
            return new ImageFormat("image/jpeg", ".jpg");
        }
        throw invalid("仅支持PNG或JPEG图片");
    }

    private static void validateDimensions(int width, int height) {
        if (width < MIN_DIMENSION || height < MIN_DIMENSION) {
            throw invalid("图片宽高不能小于128像素");
        }
        if (width > MAX_DIMENSION || height > MAX_DIMENSION || (long) width * height > MAX_PIXELS) {
            throw invalid("图片尺寸或像素总量超出限制");
        }
    }

    private static byte[] thumbnail(BufferedImage original) throws IOException {
        double scale = Math.min(1D, (double) THUMBNAIL_BOUND / Math.max(original.getWidth(), original.getHeight()));
        int width = Math.max(1, (int) Math.round(original.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(original.getHeight() * scale));
        BufferedImage output = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = output.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, width, height);
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.drawImage(original, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        if (!ImageIO.write(output, "jpeg", bytes)) {
            throw invalid("无法生成图片缩略图");
        }
        return bytes.toByteArray();
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
    }

    private static NailBusinessException invalid(String message) {
        return new NailBusinessException(NailErrorCode.STYLE_ASSET_INPUT_INVALID, message);
    }

    private record ImageFormat(String mimeType, String extension) {
    }
}
