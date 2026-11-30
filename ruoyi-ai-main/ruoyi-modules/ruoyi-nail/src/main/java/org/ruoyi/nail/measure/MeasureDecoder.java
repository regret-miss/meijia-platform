package org.ruoyi.nail.measure;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OnnxValue;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.FloatBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * RF-DETR-Seg-Nano 后端解码器（方案 §2.3 / §5.5；Python 参考实现 m0_measure.py 的 segment()）。
 *
 * <p>从 F:\nail_project\qa\ort-java-smoke\RfDetrSegDecoder.java 原样搬入（2026-09-21），
 * 仅改包名并增加 {@link #readImage(byte[])}（对象存储读出的字节不走临时文件）。
 * 该件已经过五级对拍（运行时/预处理/解码/全链路/EXIF，见 parity.log），改动任何口径即失效，
 * 必须回 F:\nail_project 重跑 ParityCheck。
 *
 * <p>刻意不依赖 Spring / OpenCV：读图走 {@link BufferedImage}，几何后处理全是纯 Java 数组运算。
 *
 * <p><b>口径（逐条对齐 Python PoC，改动即失效）：</b>
 * <ul>
 *   <li>预处理：BGR→<b>RGB</b>（2026-09-20 修正，见 verify_channel_order.py）→ squash-resize
 *       到 312×312（半像素中心，非 Letterbox）→ /255 → ImageNet RGB 归一化 → NCHW</li>
 *   <li>输出：{@code dets [1,100,4]} 归一化 cxcywh（乘原图宽高）、{@code labels [1,100,2]} 原始 logits、
 *       {@code masks [1,100,78,78]} logits</li>
 *   <li>检测分 = {@code sigmoid(labels[q][0])}，阈值 0.4。DETR 系<b>无 NMS</b>，逐 query 独立判定</li>
 *   <li>mask：sigmoid → 双线性插值到原图 → {@code >0.5} → 框外清零</li>
 * </ul>
 *
 * <p>{@code OrtEnvironment} 是进程级单例，<b>不要 close</b>（与 Spring 容器生命周期不匹配）；
 * 只关 {@code OrtSession}。{@code OrtSession} 本身线程安全，多个 worker 线程可共用一个实例。
 */
public final class MeasureDecoder implements AutoCloseable {

    public static final int RESOLUTION = 312;
    public static final int QUERIES = 100;
    public static final int MASK_RESOLUTION = 78;
    public static final float DEFAULT_SCORE_THRESHOLD = 0.4f;

    private static final float[] MEAN = {0.485f, 0.456f, 0.406f};
    private static final float[] STD = {0.229f, 0.224f, 0.225f};
    private static final String INPUT_NAME = "input";
    private static final String OUTPUT_DETS = "dets";
    private static final String OUTPUT_LABELS = "labels";
    private static final String OUTPUT_MASKS = "masks";

    private final OrtEnvironment environment;
    private final OrtSession session;
    private final float scoreThreshold;

    public MeasureDecoder(Path modelPath) throws OrtException, IOException {
        this(modelPath, DEFAULT_SCORE_THRESHOLD);
    }

    public MeasureDecoder(Path modelPath, float scoreThreshold) throws OrtException, IOException {
        this.environment = OrtEnvironment.getEnvironment();
        this.session = environment.createSession(
                Files.readAllBytes(modelPath), new OrtSession.SessionOptions());
        this.scoreThreshold = scoreThreshold;
    }

    /** 一个检出。{@code mask} 为原图尺寸的行优先位图，框外已清零。 */
    public static final class Detection {
        public final int query;
        public final float score;
        /** 原图像素 xyxy。 */
        public final float[] box;
        public final boolean[] mask;
        public final int maskWidth;
        public final int maskHeight;

        Detection(int query, float score, float[] box, boolean[] mask, int maskWidth, int maskHeight) {
            this.query = query;
            this.score = score;
            this.box = box;
            this.mask = mask;
            this.maskWidth = maskWidth;
            this.maskHeight = maskHeight;
        }

        public int maskArea() {
            int area = 0;
            for (boolean value : mask) {
                if (value) {
                    area++;
                }
            }
            return area;
        }
    }

    /** 模型原始输出。对拍第 1 级要比的就是这三个张量本身。 */
    public static final class RawOutputs {
        public final float[] dets;
        public final float[] labels;
        public final float[] masks;

        RawOutputs(float[] dets, float[] labels, float[] masks) {
            this.dets = dets;
            this.labels = labels;
            this.masks = masks;
        }
    }

    /** 只跑前向，不做解码。 */
    public RawOutputs run(float[] nchw) throws OrtException {
        try (OnnxTensor input = OnnxTensor.createTensor(
                environment, FloatBuffer.wrap(nchw), new long[]{1, 3, RESOLUTION, RESOLUTION});
             OrtSession.Result result = session.run(Map.of(INPUT_NAME, input))) {
            return new RawOutputs(
                    toFloats(result, OUTPUT_DETS),
                    toFloats(result, OUTPUT_LABELS),
                    toFloats(result, OUTPUT_MASKS));
        }
    }

    /** 生产入口：整图 → 检出列表。 */
    public List<Detection> detect(BufferedImage image) throws OrtException {
        return decode(preprocess(image), image.getWidth(), image.getHeight());
    }

    /**
     * 读 JPEG/PNG 并<b>应用 EXIF 方向</b>（方案 §5.4 后端不可省的那半边）。
     *
     * <p>为什么必须自己转：{@code cv2.imread} 会自动应用 EXIF 方向，而 <b>Java 的 ImageIO 不会</b>。
     * 2026-09-20 实测（非正方形样本 910×512、Orientation=6）：cv2 读出 512×910，ImageIO 读出 910×512。
     * 不处理就会让后端与前端/参考实现的坐标系整体错位（§5.4 的坐标契约明确禁止这类错位）。
     * 前端虽会归一化并剥离 EXIF，但后端不能依赖前端。
     */
    public static BufferedImage readImage(byte[] bytes) throws IOException {
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
        if (image == null) {
            throw new IOException("ImageIO 无法解码上传的图片");
        }
        return applyOrientation(image, readExifOrientation(bytes));
    }

    /** 按 EXIF 方向（TIFF tag 0x0112）重排像素。1 与非法值原样返回。 */
    static BufferedImage applyOrientation(BufferedImage source, int orientation) {
        if (orientation <= 1 || orientation > 8) {
            return source;
        }
        int width = source.getWidth();
        int height = source.getHeight();
        boolean swap = orientation >= 5; // 5~8 都要转置宽高
        int targetWidth = swap ? height : width;
        int targetHeight = swap ? width : height;
        int[] sourcePixels = source.getRGB(0, 0, width, height, null, 0, width);
        int[] targetPixels = new int[targetWidth * targetHeight];
        for (int y = 0; y < targetHeight; y++) {
            for (int x = 0; x < targetWidth; x++) {
                int sx;
                int sy;
                switch (orientation) {
                    case 2 -> { sx = width - 1 - x; sy = y; }
                    case 3 -> { sx = width - 1 - x; sy = height - 1 - y; }
                    case 4 -> { sx = x; sy = height - 1 - y; }
                    case 5 -> { sx = y; sy = x; }
                    case 6 -> { sx = y; sy = height - 1 - x; }
                    case 7 -> { sx = width - 1 - y; sy = height - 1 - x; }
                    default -> { sx = width - 1 - y; sy = x; } // 8
                }
                targetPixels[y * targetWidth + x] = sourcePixels[sy * width + sx];
            }
        }
        BufferedImage target = new BufferedImage(targetWidth, targetHeight, BufferedImage.TYPE_INT_RGB);
        target.setRGB(0, 0, targetWidth, targetHeight, targetPixels, 0, targetWidth);
        return target;
    }

    /**
     * 从 JPEG 字节里自解析 EXIF 方向标签（TIFF tag 0x0112）。
     *
     * <p>不引第三方库：ImageIO 的元数据树不直接暴露 EXIF，要从 unknown marker 里再挖，
     * 比直接解析 APP1 还绕。
     *
     * @return 1~8 的方向值；找不到或非 JPEG 返回 0
     */
    static int readExifOrientation(byte[] bytes) {
        if (bytes.length < 4 || (bytes[0] & 0xFF) != 0xFF || (bytes[1] & 0xFF) != 0xD8) {
            return 0;
        }
        int offset = 2;
        while (offset + 4 <= bytes.length) {
            if ((bytes[offset] & 0xFF) != 0xFF) {
                return 0;
            }
            int marker = bytes[offset + 1] & 0xFF;
            if (marker == 0xD8 || (marker >= 0xD0 && marker <= 0xD7) || marker == 0x01) {
                offset += 2;
                continue;
            }
            if (marker == 0xDA) {
                return 0; // 进入压缩数据，后面不会再有 EXIF
            }
            int length = ((bytes[offset + 2] & 0xFF) << 8) | (bytes[offset + 3] & 0xFF);
            if (length < 2) {
                return 0;
            }
            if (marker == 0xE1 && offset + 10 <= bytes.length
                    && bytes[offset + 4] == 'E' && bytes[offset + 5] == 'x'
                    && bytes[offset + 6] == 'i' && bytes[offset + 7] == 'f') {
                return parseTiffOrientation(bytes, offset + 10);
            }
            offset += 2 + length;
        }
        return 0;
    }

    /** 解析 TIFF 头（EXIF 段在 "Exif\0\0" 之后的 6 字节处）。 */
    private static int parseTiffOrientation(byte[] bytes, int tiffStart) {
        if (tiffStart + 8 > bytes.length) {
            return 0;
        }
        boolean littleEndian;
        if (bytes[tiffStart] == 'I' && bytes[tiffStart + 1] == 'I') {
            littleEndian = true;
        } else if (bytes[tiffStart] == 'M' && bytes[tiffStart + 1] == 'M') {
            littleEndian = false;
        } else {
            return 0;
        }
        int ifdOffset = readInt(bytes, tiffStart + 4, littleEndian);
        int entry = tiffStart + ifdOffset;
        if (entry < 0 || entry + 2 > bytes.length) {
            return 0;
        }
        int count = readShort(bytes, entry, littleEndian);
        for (int i = 0; i < count; i++) {
            int field = entry + 2 + i * 12;
            if (field + 12 > bytes.length) {
                return 0;
            }
            if (readShort(bytes, field, littleEndian) == 0x0112) {
                return readShort(bytes, field + 8, littleEndian);
            }
        }
        return 0;
    }

    private static int readShort(byte[] bytes, int offset, boolean littleEndian) {
        return littleEndian
                ? (bytes[offset] & 0xFF) | ((bytes[offset + 1] & 0xFF) << 8)
                : ((bytes[offset] & 0xFF) << 8) | (bytes[offset + 1] & 0xFF);
    }

    private static int readInt(byte[] bytes, int offset, boolean littleEndian) {
        return littleEndian
                ? (bytes[offset] & 0xFF) | ((bytes[offset + 1] & 0xFF) << 8)
                        | ((bytes[offset + 2] & 0xFF) << 16) | ((bytes[offset + 3] & 0xFF) << 24)
                : ((bytes[offset] & 0xFF) << 24) | ((bytes[offset + 1] & 0xFF) << 16)
                        | ((bytes[offset + 2] & 0xFF) << 8) | (bytes[offset + 3] & 0xFF);
    }

    /** 对拍入口：直接喂预处理好的 NCHW 张量，跳过读图与缩放，用于隔离运行时误差。 */
    public List<Detection> decode(float[] nchw, int width, int height) throws OrtException {
        RawOutputs raw = run(nchw);
        float[] dets = raw.dets;
        float[] labels = raw.labels;
        float[] masks = raw.masks;
        List<Detection> detections = new ArrayList<>();
        for (int query = 0; query < QUERIES; query++) {
            float score = sigmoid(labels[query * 2]); // 前景通道 0；softmax(ch0) 恒为 1 不可用
            if (score <= scoreThreshold) {
                continue;
            }
            float cx = dets[query * 4];
            float cy = dets[query * 4 + 1];
            float boxWidth = dets[query * 4 + 2];
            float boxHeight = dets[query * 4 + 3];
            float[] box = {
                    (cx - boxWidth / 2) * width,
                    (cy - boxHeight / 2) * height,
                    (cx + boxWidth / 2) * width,
                    (cy + boxHeight / 2) * height,
            };
            detections.add(new Detection(query, score, box,
                    decodeMask(masks, query, width, height, box), width, height));
        }
        return detections;
    }

    /**
     * 整图 → 归一化 NCHW。squash-resize（拉伸到正方形，不是 Letterbox）。
     *
     * <p>插值口径：半像素中心 + 双线性，插值结果先四舍五入回 uint8 再 /255 —— 对齐 cv2 的
     * uint8 定点实现（cv2.resize 对 uint8 输出的是整数，若在这里保留浮点会产生约 1/255 的偏差）。
     */
    public static float[] preprocess(BufferedImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
        float[] nchw = new float[3 * RESOLUTION * RESOLUTION];
        float scaleX = (float) width / RESOLUTION;
        float scaleY = (float) height / RESOLUTION;
        int plane = RESOLUTION * RESOLUTION;
        for (int dy = 0; dy < RESOLUTION; dy++) {
            float sourceY = (dy + 0.5f) * scaleY - 0.5f;
            int y0 = (int) Math.floor(sourceY);
            float weightY = sourceY - y0;
            int row0 = clamp(y0, 0, height - 1) * width;
            int row1 = clamp(y0 + 1, 0, height - 1) * width;
            for (int dx = 0; dx < RESOLUTION; dx++) {
                float sourceX = (dx + 0.5f) * scaleX - 0.5f;
                int x0 = (int) Math.floor(sourceX);
                float weightX = sourceX - x0;
                int column0 = clamp(x0, 0, width - 1);
                int column1 = clamp(x0 + 1, 0, width - 1);
                int p00 = pixels[row0 + column0];
                int p01 = pixels[row0 + column1];
                int p10 = pixels[row1 + column0];
                int p11 = pixels[row1 + column1];
                int index = dy * RESOLUTION + dx;
                for (int channel = 0; channel < 3; channel++) {
                    int shift = 16 - channel * 8; // getRGB 打包顺序 0xAARRGGBB
                    float value = bilinearValue(p00, p01, p10, p11, shift, weightX, weightY);
                    nchw[channel * plane + index] =
                            (Math.round(value) / 255.0f - MEAN[channel]) / STD[channel];
                }
            }
        }
        return nchw;
    }

    private static float bilinearValue(int p00, int p01, int p10, int p11,
                                       int shift, float weightX, float weightY) {
        float v00 = (p00 >> shift) & 0xFF;
        float v01 = (p01 >> shift) & 0xFF;
        float v10 = (p10 >> shift) & 0xFF;
        float v11 = (p11 >> shift) & 0xFF;
        return v00 * (1 - weightX) * (1 - weightY)
                + v01 * weightX * (1 - weightY)
                + v10 * (1 - weightX) * weightY
                + v11 * weightX * weightY;
    }

    private static boolean[] decodeMask(float[] masks, int query, int width, int height, float[] box) {
        int plane = MASK_RESOLUTION * MASK_RESOLUTION;
        float[] probabilities = new float[plane];
        for (int i = 0; i < plane; i++) {
            probabilities[i] = sigmoid(masks[query * plane + i]);
        }
        int left = Math.max(0, (int) box[0]);
        int top = Math.max(0, (int) box[1]);
        int right = Math.min(width, (int) Math.ceil(box[2]));
        int bottom = Math.min(height, (int) Math.ceil(box[3]));
        boolean[] mask = new boolean[width * height];
        if (right <= left || bottom <= top) {
            return mask;
        }
        float scaleX = (float) MASK_RESOLUTION / width;
        float scaleY = (float) MASK_RESOLUTION / height;
        for (int y = top; y < bottom; y++) {
            float sourceY = (y + 0.5f) * scaleY - 0.5f;
            for (int x = left; x < right; x++) {
                float sourceX = (x + 0.5f) * scaleX - 0.5f;
                mask[y * width + x] =
                        sampleBilinear(probabilities, MASK_RESOLUTION, sourceX, sourceY) > 0.5f;
            }
        }
        return mask;
    }

    private static float sampleBilinear(float[] source, int size, float x, float y) {
        int x0 = (int) Math.floor(x);
        int y0 = (int) Math.floor(y);
        float weightX = x - x0;
        float weightY = y - y0;
        int x0c = clamp(x0, 0, size - 1);
        int x1c = clamp(x0 + 1, 0, size - 1);
        int y0c = clamp(y0, 0, size - 1);
        int y1c = clamp(y0 + 1, 0, size - 1);
        float v00 = source[y0c * size + x0c];
        float v01 = source[y0c * size + x1c];
        float v10 = source[y1c * size + x0c];
        float v11 = source[y1c * size + x1c];
        return v00 * (1 - weightX) * (1 - weightY)
                + v01 * weightX * (1 - weightY)
                + v10 * (1 - weightX) * weightY
                + v11 * weightX * weightY;
    }

    private static float[] toFloats(OrtSession.Result result, String name) {
        OnnxValue value = result.get(name)
                .orElseThrow(() -> new IllegalStateException("输出里没有 " + name));
        if (!(value instanceof OnnxTensor tensor)) {
            throw new IllegalStateException("输出不是 OnnxTensor：" + value);
        }
        try {
            FloatBuffer buffer = tensor.getFloatBuffer();
            float[] out = new float[buffer.remaining()];
            buffer.get(out);
            return out;
        } catch (Exception e) {
            throw new IllegalStateException("读取 float 输出失败：" + name, e);
        }
    }

    public static float sigmoid(float x) {
        return (float) (1.0 / (1.0 + Math.exp(-x)));
    }

    private static int clamp(int value, int min, int max) {
        return value < min ? min : Math.min(value, max);
    }

    @Override
    public void close() throws OrtException {
        session.close(); // environment 是单例，不关
    }
}
