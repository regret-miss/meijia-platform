package org.ruoyi.nail.creation.provider;

import lombok.extern.slf4j.Slf4j;
import org.ruoyi.common.chat.domain.vo.chat.ChatModelVo;
import org.ruoyi.common.chat.entity.image.ImageContext;
import org.ruoyi.common.chat.factory.ImageServiceFactory;
import org.ruoyi.common.chat.service.chat.IChatModelService;
import org.ruoyi.nail.creation.config.CreationProperties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.Base64;

/**
 * Phase 2 多模型生图网关适配器：
 * 桥接 ruoyi-chat 的 IChatModelService + ImageServiceFactory（如 AtlasCloud openai/gpt-image-2/text-to-image & edit），
 * 自动处理参考图 uploadMedia 上传与文生图/图生图模型切换，使 ruoyi-nail 可零侵入做多模型路由与 A/B 横评。
 */
@Slf4j
@Component
public class ChatGatewayImageProvider implements ImageGenerationProvider {

    public static final String PROVIDER_CODE = "chat-gateway";

    private final CreationProperties properties;
    private final GenerationHttp http;
    private final ObjectProvider<IChatModelService> chatModelServiceProvider;
    private final ObjectProvider<ImageServiceFactory> imageServiceFactoryProvider;

    public ChatGatewayImageProvider(CreationProperties properties,
                                    GenerationHttp http,
                                    ObjectProvider<IChatModelService> chatModelServiceProvider,
                                    ObjectProvider<ImageServiceFactory> imageServiceFactoryProvider) {
        this.properties = properties;
        this.http = http;
        this.chatModelServiceProvider = chatModelServiceProvider;
        this.imageServiceFactoryProvider = imageServiceFactoryProvider;
    }

    @Override
    public String providerCode() {
        return PROVIDER_CODE;
    }

    @Override
    public GeneratedImage generate(GenerationCommand command) {
        IChatModelService modelService = chatModelServiceProvider.getIfAvailable();
        ImageServiceFactory imageFactory = imageServiceFactoryProvider.getIfAvailable();
        if (modelService == null || imageFactory == null) {
            throw new ProviderUnavailableException("ruoyi-chat image gateway is not available");
        }
        boolean hasReference = !command.referenceDataUris().isEmpty();
        String targetModel = resolveTargetModel(command.modelCode(), hasReference);
        ChatModelVo modelConfig = modelService.selectModelByName(targetModel);
        if (modelConfig == null || !StringUtils.hasText(modelConfig.getProviderCode())) {
            throw new ProviderUnavailableException("chat_model not found for image generation: " + targetModel);
        }

        return command.modelCall().invoke(PROVIDER_CODE, targetModel, () -> {
            try {
                var imageService = imageFactory.getOriginalService(modelConfig.getProviderCode());
                String uploadedRefUrl = null;
                if (hasReference) {
                    uploadedRefUrl = uploadFirstReference(imageService, modelConfig, command.referenceDataUris().get(0));
                }
                Integer seed = command.seed() == null ? null : (int) Math.floorMod(command.seed(), Integer.MAX_VALUE);
                String result = imageService.generateImage(ImageContext.builder()
                    .chatModelVo(modelConfig)
                    .prompt(command.prompt())
                    .size(StringUtils.hasText(command.aspectRatio()) ? command.aspectRatio().trim() : "3:4")
                    .seed(seed)
                    .image(uploadedRefUrl)
                    .build());
                if (!StringUtils.hasText(result)) {
                    throw new ProviderUnavailableException("chat-gateway returned empty image result for " + targetModel);
                }
                byte[] bytes = resolveImageBytes(result);
                return toGeneratedImage(bytes);
            } catch (ProviderUnavailableException known) {
                throw known;
            } catch (Exception failure) {
                throw new ProviderUnavailableException("chat-gateway generation failed for " + targetModel + ": "
                    + failure.getMessage());
            }
        });
    }

    private String resolveTargetModel(String requestedModel, boolean hasReference) {
        CreationProperties.ChatGateway cfg = properties.getChatGateway();
        if (StringUtils.hasText(requestedModel)
            && !requestedModel.startsWith("ep-")
            && !requestedModel.startsWith("mock-")) {
            return requestedModel.trim();
        }
        if (hasReference && StringUtils.hasText(cfg.getEditModel())) {
            return cfg.getEditModel().trim();
        }
        if (StringUtils.hasText(cfg.getTextToImageModel())) {
            return cfg.getTextToImageModel().trim();
        }
        throw new ProviderUnavailableException("chat-gateway image model is not configured");
    }

    private String uploadFirstReference(org.ruoyi.common.chat.service.image.IImageGenerationService imageService,
                                        ChatModelVo modelConfig, String refUri) {
        if (!StringUtils.hasText(refUri)) {
            return null;
        }
        if (refUri.startsWith("https://") || refUri.startsWith("http://")) {
            return refUri;
        }
        int comma = refUri.indexOf(";base64,");
        if (!refUri.startsWith("data:") || comma < 0) {
            return null;
        }
        String mime = refUri.substring("data:".length(), comma);
        String b64 = refUri.substring(comma + ";base64,".length());
        byte[] bytes = Base64.getDecoder().decode(b64);
        String ext = "image/png".equals(mime) ? "png" : "jpg";
        return imageService.uploadMedia(modelConfig, bytes, "nail-ref." + ext, mime);
    }

    private byte[] resolveImageBytes(String result) {
        String trimmed = result.trim();
        if (trimmed.startsWith("data:") && trimmed.contains(";base64,")) {
            String b64 = trimmed.substring(trimmed.indexOf(";base64,") + ";base64,".length());
            return Base64.getDecoder().decode(b64);
        }
        if (trimmed.startsWith("https://") || trimmed.startsWith("http://")) {
            try {
                return http.download(trimmed);
            } catch (GenerationHttp.GenerationHttpException failure) {
                throw new ProviderUnavailableException("chat-gateway download failed: " + failure.getMessage());
            }
        }
        throw new ProviderUnavailableException("unsupported chat-gateway image result format");
    }

    private GeneratedImage toGeneratedImage(byte[] bytes) {
        String mimeType = detectMimeType(bytes);
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));
            if (img != null) {
                return new GeneratedImage(bytes, mimeType, img.getWidth(), img.getHeight());
            }
        } catch (Exception ignored) {
            // 尺寸解析失败不阻断返回
        }
        return new GeneratedImage(bytes, mimeType, 0, 0);
    }

    private String detectMimeType(byte[] bytes) {
        if (bytes.length >= 8
            && (bytes[0] & 0xff) == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4e && bytes[3] == 0x47) {
            return "image/png";
        }
        if (bytes.length >= 3 && (bytes[0] & 0xff) == 0xff && (bytes[1] & 0xff) == 0xd8) {
            return "image/jpeg";
        }
        if (bytes.length >= 12
            && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
            && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') {
            return "image/webp";
        }
        throw new ProviderUnavailableException("chat-gateway returned unsupported image bytes");
    }
}
