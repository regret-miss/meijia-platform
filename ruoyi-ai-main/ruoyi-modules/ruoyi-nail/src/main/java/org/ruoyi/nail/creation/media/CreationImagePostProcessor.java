package org.ruoyi.nail.creation.media;

import lombok.extern.slf4j.Slf4j;
import org.ruoyi.nail.creation.provider.GeneratedImage;
import org.springframework.stereotype.Component;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.awt.image.ConvolveOp;
import java.awt.image.Kernel;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Iterator;

/**
 * 出图后处理：Unsharp Mask 轻量锐化（移植自已验证的 likeadmin 美甲实现）。
 * 在结果落存储前做一次边缘锐化，不改变生成内容；任何异常都回退为原图，绝不阻塞生成流程。
 */
@Slf4j
@Component
public class CreationImagePostProcessor {

    public GeneratedImage apply(GeneratedImage image, double amount) {
        if (image == null || image.bytes().length == 0 || amount <= 0) {
            return image;
        }
        try {
            BufferedImage source = ImageIO.read(new ByteArrayInputStream(image.bytes()));
            if (source == null) {
                return image;
            }
            BufferedImage sharpened = unsharpMask(source, (float) amount);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            if ("image/jpeg".equals(image.mimeType())) {
                writeHighQualityJpeg(sharpened, out);
            } else {
                ImageIO.write(sharpened, "png", out);
            }
            byte[] bytes = out.toByteArray();
            return new GeneratedImage(bytes, image.mimeType(), sharpened.getWidth(), sharpened.getHeight());
        } catch (Exception failure) {
            log.warn("Creation image sharpening failed and fell back to the raw image, type={}",
                failure.getClass().getSimpleName());
            return image;
        }
    }

    private void writeHighQualityJpeg(BufferedImage image, ByteArrayOutputStream out) throws Exception {
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
        if (!writers.hasNext()) {
            ImageIO.write(image, "jpg", out);
            return;
        }
        ImageWriter writer = writers.next();
        try (ImageOutputStream ios = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(ios);
            ImageWriteParam param = writer.getDefaultWriteParam();
            if (param.canWriteCompressed()) {
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(0.95F);
            }
            writer.write(null, new IIOImage(image, null, null), param);
        } finally {
            writer.dispose();
        }
    }

    private BufferedImage unsharpMask(BufferedImage source, float amount) {
        BufferedImage output = new BufferedImage(source.getWidth(), source.getHeight(), source.getType());
        Graphics2D graphics = output.createGraphics();
        try {
            graphics.drawImage(source, 0, 0, null);
        } finally {
            graphics.dispose();
        }
        float radius = 1.6F;
        int kernelSize = 3;
        // result = (1 + amount) * original - amount * blur(original)
        float[] gaussian = gaussianKernel(radius, kernelSize);
        float[] kernel = new float[gaussian.length];
        int center = kernelSize * kernelSize / 2;
        for (int index = 0; index < kernel.length; index++) {
            kernel[index] = (index == center ? 1F + amount : 0F) - amount * gaussian[index];
        }
        ConvolveOp op = new ConvolveOp(new Kernel(kernelSize, kernelSize, kernel),
            ConvolveOp.EDGE_NO_OP, null);
        return op.filter(output, null);
    }

    private float[] gaussianKernel(float radius, int size) {
        float[] kernel = new float[size * size];
        float sigma = radius / 2F;
        float sum = 0F;
        int center = size / 2;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int dx = x - center;
                int dy = y - center;
                float value = (float) Math.exp(-(dx * dx + dy * dy) / (2F * sigma * sigma));
                kernel[y * size + x] = value;
                sum += value;
            }
        }
        for (int index = 0; index < kernel.length; index++) {
            kernel[index] /= sum;
        }
        return kernel;
    }
}
