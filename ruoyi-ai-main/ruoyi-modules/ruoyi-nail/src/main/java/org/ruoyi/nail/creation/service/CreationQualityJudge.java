package org.ruoyi.nail.creation.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ImageContent;
import dev.langchain4j.data.message.TextContent;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.common.chat.domain.vo.chat.ChatModelVo;
import org.ruoyi.common.chat.service.chat.IChatModelService;
import org.ruoyi.factory.ChatServiceFactory;
import org.ruoyi.nail.creation.config.CreationProperties;
import org.ruoyi.nail.creation.provider.GeneratedImage;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Base64;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Phase 2 VLM 视觉质检器（4 维度自动筛废片）：
 * 复用 ruoyi-chat 多模态模型评估候选生图：
 * 1. 解剖/数量（30分）：上手图严格 5 指自然不畸变，设计板严格 10 枚独立甲片
 * 2. 小红书实拍感（30分）：自然窗光与生活化景深，非塑料 CG 棚拍假手
 * 3. 需求还原度（25分）：甲型、材质光效、纹样与用户描述一致
 * 4. 画面洁净度（15分）：无乱码文字、无水印、无贴片浮边穿帮
 * 未配置视觉模型或超时时返回 Optional.empty()，不阻断正常出图。
 */
@Slf4j
@Component
public class CreationQualityJudge {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    public record QualityVerdict(
        int totalScore,
        int anatomyScore,
        int realismScore,
        int fidelityScore,
        int cleanlinessScore,
        boolean pass,
        String defects,
        String retryHint
    ) { }

    private final CreationProperties properties;
    private final ObjectProvider<IChatModelService> chatModelServiceProvider;
    private final ObjectProvider<ChatServiceFactory> chatServiceFactoryProvider;

    public CreationQualityJudge(CreationProperties properties,
                                ObjectProvider<IChatModelService> chatModelServiceProvider,
                                ObjectProvider<ChatServiceFactory> chatServiceFactoryProvider) {
        this.properties = properties;
        this.chatModelServiceProvider = chatModelServiceProvider;
        this.chatServiceFactoryProvider = chatServiceFactoryProvider;
    }

    public boolean isAvailable() {
        CreationProperties.QualityGate cfg = properties.getQualityGate();
        return cfg != null && cfg.isEnabled() && StringUtils.hasText(cfg.getVisionModelName())
            && chatModelServiceProvider.getIfAvailable() != null
            && chatServiceFactoryProvider.getIfAvailable() != null;
    }

    public Optional<QualityVerdict> evaluate(GeneratedImage image, String creativeMode, String userPrompt) {
        if (image == null || image.bytes() == null || image.bytes().length == 0 || !isAvailable()) {
            return Optional.empty();
        }
        CreationProperties.QualityGate cfg = properties.getQualityGate();
        try {
            ChatModelVo modelConfig = chatModelServiceProvider.getIfAvailable()
                .selectModelByName(cfg.getVisionModelName().trim());
            if (modelConfig == null || !StringUtils.hasText(modelConfig.getProviderCode())) {
                return Optional.empty();
            }
            ChatModel chatModel = chatServiceFactoryProvider.getIfAvailable()
                .getOriginalService(modelConfig.getProviderCode())
                .buildChatModel(modelConfig);
            String base64 = Base64.getEncoder().encodeToString(image.bytes());
            String mime = StringUtils.hasText(image.mimeType()) ? image.mimeType() : "image/jpeg";
            String instruction = buildRubricPrompt(creativeMode, userPrompt);
            long timeoutMs = cfg.getTimeout() == null ? 12000L : Math.max(2000L, cfg.getTimeout().toMillis());

            String raw = CompletableFuture.supplyAsync(() -> {
                ChatResponse response = chatModel.chat(ChatRequest.builder()
                    .messages(UserMessage.from(
                        TextContent.from(instruction),
                        ImageContent.from(base64, mime)))
                    .build());
                AiMessage ai = response == null ? null : response.aiMessage();
                return ai == null ? "" : ai.text();
            }).orTimeout(timeoutMs, TimeUnit.MILLISECONDS).join();

            return parseVerdict(raw, cfg.getPassScore());
        } catch (Exception ex) {
            log.debug("CreationQualityJudge skipped: {}", ex.getMessage());
            return Optional.empty();
        }
    }

    static Optional<QualityVerdict> parseVerdict(String raw, int passScore) {
        if (!StringUtils.hasText(raw)) {
            return Optional.empty();
        }
        try {
            String trimmed = raw.trim();
            int start = trimmed.indexOf('{');
            int end = trimmed.lastIndexOf('}');
            if (start < 0 || end <= start) {
                return Optional.empty();
            }
            JsonNode node = MAPPER.readTree(trimmed.substring(start, end + 1));
            int anatomy = clamp(node.path("anatomyScore").asInt(0), 0, 30);
            int realism = clamp(node.path("realismScore").asInt(0), 0, 30);
            int fidelity = clamp(node.path("fidelityScore").asInt(0), 0, 25);
            int cleanliness = clamp(node.path("cleanlinessScore").asInt(0), 0, 15);
            int total = node.has("totalScore")
                ? clamp(node.path("totalScore").asInt(anatomy + realism + fidelity + cleanliness), 0, 100)
                : anatomy + realism + fidelity + cleanliness;
            String defects = node.path("defects").asText("").trim();
            String retryHint = node.path("retryHint").asText("").trim();
            boolean pass = total >= passScore && anatomy >= 20 && cleanliness >= 10;
            return Optional.of(new QualityVerdict(total, anatomy, realism, fidelity, cleanliness, pass, defects, retryHint));
        } catch (Exception ex) {
            return Optional.empty();
        }
    }

    private static String buildRubricPrompt(String creativeMode, String userPrompt) {
        String modeRule = "DESIGN_BOARD".equals(creativeMode)
            ? "Expect exactly 10 detached press-on nail tips in two neat rows of 5, zero human fingers."
            : "Expect one natural graceful hand with anatomically accurate fingers (no extra/fused/twisted fingers) and authentic Xiaohongshu natural daylight photography.";
        return "You are a strict visual QA inspector for luxury press-on nail photography. "
            + modeRule + " "
            + "User concept: " + (userPrompt == null ? "" : userPrompt.trim()) + ". "
            + "Return ONLY compact JSON with integer fields: "
            + "{\"anatomyScore\":0-30,\"realismScore\":0-30,\"fidelityScore\":0-25,\"cleanlinessScore\":0-15,"
            + "\"totalScore\":0-100,\"defects\":\"short summary\",\"retryHint\":\"one concise English visual fix if totalScore < 80, else empty\"}.";
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
