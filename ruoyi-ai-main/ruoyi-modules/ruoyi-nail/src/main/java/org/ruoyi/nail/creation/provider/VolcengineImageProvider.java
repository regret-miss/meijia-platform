package org.ruoyi.nail.creation.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.nail.creation.config.CreationProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 火山方舟 Seedream 生图 Provider。从已验证的 likeadmin 美甲实现移植，
 * 保留三条实测约束：
 * 1. Seedream 5.0 端点图像面积必须落在 3,686,400 ~ 4,624,220 像素之间，
 *    1.5K 档低于下限、4K 档超上限都会被 400 拒绝，因此一律按 2K 档出图；
 * 2. guidance_scale / sequential_image_generation 传给 5.0 端点会直接 400，不发送；
 * 3. 主模型失败后按 fallbackModels 逐个降级，最后一个失败才抛出。
 * 传输层经 {@link GenerationHttp} 注入，单元测试不触网。
 */
@Slf4j
@Component
public class VolcengineImageProvider implements ImageGenerationProvider {

    public static final String PROVIDER_CODE = "volcengine";

    private static final Map<String, String> TWO_K_SIZES = Map.ofEntries(
        Map.entry("1:1", "2048x2048"), Map.entry("16:9", "2560x1440"), Map.entry("9:16", "1440x2560"),
        Map.entry("4:3", "2304x1728"), Map.entry("3:4", "1728x2304"), Map.entry("3:2", "2496x1664"),
        Map.entry("2:3", "1664x2496"), Map.entry("21:9", "3024x1296"));

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final CreationProperties properties;
    private final GenerationHttp http;

    public VolcengineImageProvider(CreationProperties properties, GenerationHttp http) {
        this.properties = properties;
        this.http = http;
    }

    public record LayerDecomposeRequest(
        String imageDataUri,
        String prompt,
        int maxImages,
        boolean textRecognition
    ) { }

    public record DecomposedLayer(
        int zIndex,
        String name,
        String description,
        String background,
        int width,
        int height,
        List<Integer> bboxAbsolute,
        List<Integer> bboxNormalized,
        String recognizedText,
        byte[] bytes,
        String mimeType
    ) { }

    public record LayerDecomposeResult(
        String modelUsed,
        List<DecomposedLayer> layers
    ) { }

    public static boolean isSeedream55(String model) {
        if (!StringUtils.hasText(model)) {
            return false;
        }
        String lower = model.trim().toLowerCase();
        return lower.contains("seedream-5-5") || lower.contains("seedream-5.5") || lower.contains("5-5-26");
    }

    @Override
    public String providerCode() {
        return PROVIDER_CODE;
    }

    @Override
    public GeneratedImage generate(GenerationCommand command) {
        CreationProperties.Volcengine config = properties.getVolcengine();
        if (!StringUtils.hasText(config.getApiKey())) {
            throw new ProviderUnavailableException("volcengine ark api key is not configured");
        }
        String lastError = "no candidate model available";
        for (String model : modelCandidates(config, command.modelCode(), command.wantsTransparentBackground())) {
            try {
                return command.modelCall().invoke(PROVIDER_CODE, model, () -> generateWithModel(command, config, model));
            } catch (ProviderUnavailableException failure) {
                lastError = failure.getMessage();
                log.warn("Volcengine image generation failed for model {}, trying next candidate: {}", model, lastError);
            }
        }
        throw new ProviderUnavailableException("all volcengine image models failed: " + lastError);
    }

    /**
     * Doubao-Seedream-5.5 原生图层拆分：把单张设计板或海报拆解为底图（z_index=0）+ 多个独立透明底 RGBA PNG 图层（含语义名称、边界框与可选 OCR 文本）。
     */
    public LayerDecomposeResult decomposeLayers(LayerDecomposeRequest request) {
        CreationProperties.Volcengine config = properties.getVolcengine();
        if (!StringUtils.hasText(config.getApiKey())) {
            throw new ProviderUnavailableException("volcengine ark api key is not configured");
        }
        if (request == null || !StringUtils.hasText(request.imageDataUri())) {
            throw new ProviderUnavailableException("layer decomposition requires a single source image");
        }
        String model = StringUtils.hasText(config.getLayerModel())
            ? config.getLayerModel().trim()
            : "doubao-seedream-5-5-261028";
        int maxImages = Math.max(2, Math.min(99, request.maxImages() > 0 ? request.maxImages() : 12));

        ObjectNode body = MAPPER.createObjectNode();
        body.put("model", model);
        body.put("image", request.imageDataUri().trim());
        if (StringUtils.hasText(request.prompt())) {
            body.put("prompt", request.prompt().trim());
        }
        body.put("layer_decomposition", true);
        ObjectNode options = MAPPER.createObjectNode();
        options.put("max_images", maxImages);
        options.put("text_recognition", request.textRecognition());
        body.set("layer_decomposition_options", options);
        body.put("response_format", "url");
        body.put("watermark", false);

        String responseBody;
        try {
            responseBody = http.postJson(config.getBaseUrl() + "/images/generations",
                Map.of("Authorization", "Bearer " + config.getApiKey()), body.toString());
        } catch (GenerationHttp.GenerationHttpException transportFailure) {
            throw new ProviderUnavailableException("volcengine layer decomposition failed for model " + model
                + ": HTTP " + transportFailure.statusCode() + " " + transportFailure.getMessage());
        }
        return parseLayerDecomposeResult(responseBody, model, config);
    }

    private LayerDecomposeResult parseLayerDecomposeResult(String responseBody, String model,
                                                           CreationProperties.Volcengine config) {
        JsonNode root;
        try {
            root = MAPPER.readTree(responseBody);
        } catch (Exception invalidJson) {
            throw new ProviderUnavailableException("volcengine returned invalid json for layer decomposition " + model);
        }
        JsonNode error = root.path("error");
        if (error.isObject() && StringUtils.hasText(error.path("message").asText())) {
            throw new ProviderUnavailableException("volcengine rejected layer decomposition " + model + ": "
                + error.path("code").asText("") + " " + error.path("message").asText());
        }
        JsonNode data = root.path("data");
        if (!data.isArray() || data.isEmpty()) {
            throw new ProviderUnavailableException("volcengine returned no decomposed layers for model " + model);
        }
        String actualModel = StringUtils.hasText(root.path("model").asText()) ? root.path("model").asText() : model;
        List<DecomposedLayer> layers = new ArrayList<>(data.size());
        for (int i = 0; i < data.size(); i++) {
            JsonNode item = data.get(i);
            byte[] bytes = readImageBytes(item, config);
            GeneratedImage img = toGeneratedImage(bytes);
            int zIndex = item.has("z_index") ? item.path("z_index").asInt(i) : i;
            String name = item.path("name").asText(zIndex == 0 ? "背景底图" : "图层 " + zIndex);
            String desc = item.path("description").asText("");
            String bg = item.path("background").asText(zIndex == 0 ? "opaque" : "transparent");
            List<Integer> absBox = parseIntArray(item.path("bounding_box").path("absolute"));
            List<Integer> normBox = parseIntArray(item.path("bounding_box").path("normalized"));
            String text = extractRecognizedText(item.path("text_recognition"));
            layers.add(new DecomposedLayer(
                zIndex, name, desc, bg, img.width(), img.height(),
                absBox, normBox, text, bytes, img.mimeType()));
        }
        return new LayerDecomposeResult(actualModel, List.copyOf(layers));
    }

    private List<Integer> parseIntArray(JsonNode node) {
        if (node == null || !node.isArray() || node.isEmpty()) {
            return List.of();
        }
        List<Integer> out = new ArrayList<>(node.size());
        for (JsonNode n : node) {
            out.add(n.asInt());
        }
        return List.copyOf(out);
    }

    private String extractRecognizedText(JsonNode textNode) {
        if (textNode == null || textNode.isMissingNode() || textNode.isNull()) {
            return "";
        }
        if (textNode.isTextual()) {
            return textNode.asText("");
        }
        StringBuilder sb = new StringBuilder();
        collectTextField(textNode, sb);
        return sb.toString().trim();
    }

    private void collectTextField(JsonNode node, StringBuilder sb) {
        if (node == null || node.isNull()) {
            return;
        }
        if (node.isObject()) {
            for (String key : List.of("text", "content")) {
                if (node.has(key) && node.path(key).isTextual()) {
                    String t = node.path(key).asText("").trim();
                    if (!t.isEmpty()) {
                        if (!sb.isEmpty()) sb.append(" ");
                        sb.append(t);
                    }
                }
            }
            node.fields().forEachRemaining(entry -> {
                if (!"text".equals(entry.getKey()) && !"content".equals(entry.getKey())) {
                    collectTextField(entry.getValue(), sb);
                }
            });
        } else if (node.isArray()) {
            for (JsonNode child : node) {
                collectTextField(child, sb);
            }
        }
    }

    private GeneratedImage generateWithModel(GenerationCommand command, CreationProperties.Volcengine config,
                                             String model) {
        boolean is55 = isSeedream55(model);
        ObjectNode body = MAPPER.createObjectNode();
        body.put("model", model);
        body.put("prompt", command.prompt());
        body.put("size", resolveSize(command.aspectRatio()));
        body.put("response_format", "b64_json");
        // Seedream 5.5 官方规范不要求/不推荐使用 seed；5.0 系列保留 seed 便于复现
        if (!is55) {
            body.put("seed", normalizedSeed(command.seed()));
        }
        body.put("watermark", false);
        if (is55 && command.wantsTransparentBackground()) {
            body.put("background", "transparent");
            body.put("output_format", "png");
        } else if (is55 && StringUtils.hasText(command.outputFormat())) {
            body.put("output_format", command.outputFormat().trim().toLowerCase());
        }
        if (!command.referenceDataUris().isEmpty()) {
            ArrayNode images = MAPPER.createArrayNode();
            for (String uri : command.referenceDataUris()) {
                if (StringUtils.hasText(uri)) {
                    images.add(uri.trim());
                }
            }
            if (!images.isEmpty()) {
                body.set("image", images);
            }
        }
        String responseBody;
        try {
            responseBody = http.postJson(config.getBaseUrl() + "/images/generations",
                Map.of("Authorization", "Bearer " + config.getApiKey()), body.toString());
        } catch (GenerationHttp.GenerationHttpException transportFailure) {
            throw new ProviderUnavailableException("volcengine transport failure for model " + model
                + ": HTTP " + transportFailure.statusCode() + " " + transportFailure.getMessage());
        }
        JsonNode imageNode = parseImageNode(responseBody, model);
        byte[] bytes = readImageBytes(imageNode, config);
        return toGeneratedImage(bytes);
    }

    private JsonNode parseImageNode(String responseBody, String model) {
        JsonNode root;
        try {
            root = MAPPER.readTree(responseBody);
        } catch (Exception invalidJson) {
            throw new ProviderUnavailableException("volcengine returned invalid json for model " + model);
        }
        JsonNode error = root.path("error");
        if (error.isObject() && StringUtils.hasText(error.path("message").asText())) {
            throw new ProviderUnavailableException("volcengine rejected model " + model + ": "
                + error.path("code").asText("") + " " + error.path("message").asText());
        }
        JsonNode data = root.path("data");
        if (!data.isArray() || data.isEmpty()) {
            throw new ProviderUnavailableException("volcengine returned no image for model " + model);
        }
        return data.get(0);
    }

    private byte[] readImageBytes(JsonNode imageNode, CreationProperties.Volcengine config) {
        String b64 = imageNode.path("b64_json").asText("");
        if (StringUtils.hasText(b64)) {
            try {
                return java.util.Base64.getDecoder().decode(b64);
            } catch (IllegalArgumentException corruptBase64) {
                throw new ProviderUnavailableException("volcengine b64_json payload is corrupt");
            }
        }
        String url = imageNode.path("url").asText("");
        if (StringUtils.hasText(url)) {
            try {
                return http.download(url);
            } catch (GenerationHttp.GenerationHttpException transportFailure) {
                throw new ProviderUnavailableException("volcengine image download failed: "
                    + transportFailure.getMessage());
            }
        }
        throw new ProviderUnavailableException("volcengine image payload is empty");
    }

    private List<String> modelCandidates(CreationProperties.Volcengine config, String requestedModel,
                                         boolean requiresTransparent) {
        List<String> models = new ArrayList<>();
        if (requiresTransparent) {
            if (isSeedream55(requestedModel)) {
                models.add(requestedModel.trim());
            }
            if (StringUtils.hasText(config.getLayerModel()) && !models.contains(config.getLayerModel().trim())) {
                models.add(config.getLayerModel().trim());
            }
            if (isSeedream55(config.getModel()) && !models.contains(config.getModel().trim())) {
                models.add(config.getModel().trim());
            }
            if (models.isEmpty()) {
                models.add("doubao-seedream-5-5-261028");
            }
            return models;
        }
        models.add(StringUtils.hasText(requestedModel) ? requestedModel.trim() : config.getModel());
        if (config.getFallbackModels() != null) {
            for (String fallback : config.getFallbackModels()) {
                if (StringUtils.hasText(fallback) && !models.contains(fallback)) {
                    models.add(fallback);
                }
            }
        }
        models.removeIf(model -> !StringUtils.hasText(model));
        if (models.isEmpty()) {
            throw new ProviderUnavailableException("volcengine model is not configured");
        }
        return models;
    }

    private long normalizedSeed(Long seed) {
        if (seed == null || seed <= 0) {
            return java.util.concurrent.ThreadLocalRandom.current().nextLong(1, Integer.MAX_VALUE);
        }
        return Math.floorMod(seed, Integer.MAX_VALUE);
    }

    private String resolveSize(String aspectRatio) {
        return TWO_K_SIZES.getOrDefault(aspectRatio == null ? "" : aspectRatio.trim(), "2048x2048");
    }

    private GeneratedImage toGeneratedImage(byte[] bytes) {
        String mimeType = detectMimeType(bytes);
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
            if (image != null) {
                return new GeneratedImage(bytes, mimeType, image.getWidth(), image.getHeight());
            }
        } catch (Exception ignored) {
            // 解析尺寸失败不阻塞出图，宽高回退为 0。
        }
        return new GeneratedImage(bytes, mimeType, 0, 0);
    }

    private String detectMimeType(byte[] bytes) {
        if (bytes.length >= 8
            && (bytes[0] & 0xff) == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4e && bytes[3] == 0x47
            && bytes[4] == 0x0d && bytes[5] == 0x0a && bytes[6] == 0x1a && bytes[7] == 0x0a) {
            return "image/png";
        }
        if (bytes.length >= 3 && (bytes[0] & 0xff) == 0xff && (bytes[1] & 0xff) == 0xd8
            && (bytes[2] & 0xff) == 0xff) {
            return "image/jpeg";
        }
        throw new ProviderUnavailableException("volcengine returned unsupported image content");
    }
}
