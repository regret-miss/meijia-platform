package org.ruoyi.nail.creation.service;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.common.chat.domain.vo.chat.ChatModelVo;
import org.ruoyi.common.chat.service.chat.IChatModelService;
import org.ruoyi.factory.ChatServiceFactory;
import org.ruoyi.nail.creation.config.CreationProperties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * 美甲视觉导演（LLM Prompt Director）：
 * 1. direct(): 将用户口语/残缺中文、3 类图生图场景与工艺参数转译为小红书自然光实拍英文摄影脚本；
 * 2. enhanceChineseBrief(): 供前端“AI 帮我润色”把“显白秋冬”等大白话扩写成可直接编辑的高定中文美甲需求。
 * 未配置模型、超时或调用异常时静默返回 empty，由 NailPromptEnricher 与 CreationPromptCompiler 零延迟兜底。
 */
@Slf4j
@Component
public class CreationPromptDirector {

    private static final int MIN_DIRECTED_LENGTH = 30;
    private static final int MAX_DIRECTED_LENGTH = 1800;

    private static final String SYSTEM_PROMPT = """
        You are a top Xiaohongshu luxury press-on nail art creative director & photographer for Seedream 5.0 image generation.
        Convert the user's brief (even if very short, vague, or colloquial like "显白" or "过年") into ONE vivid, concrete, high-taste English photography prompt (80 to 150 words).

        Strict visual rules:
        1. Output ONLY the final English prompt text. No titles, no markdown, no bullet points, no quotes, no explanations.
        2. Strip all non-visual metadata and conversational filler ("帮我画", brand names, copyright attribution, historical stories). Never render text, logos, or watermarks.
        3. ALWAYS upgrade vague user words into concrete salon nail craftsmanship:
           - Specify sheer/translucent base gel depth, harmonious 1-2 tone color palette, hero accent nails (1-2 focal nails) vs clean companion nails, and optical finish (glass-bead magnetic cat-eye halo, syrup jelly translucency, sculpted 3D relief, micro-French, fine gold foil). Never generate boring plain opaque solid plastic nails unless explicitly requested.
        4. Handle reference image scenario strictly:
           - STYLE_REMIX: Extract the nail art aesthetic, color mood and craft from the reference nail image, completely discarding any watermarks, messy background or original hands; apply the user's requested changes cleanly.
           - OOTD_MATCH: The reference image is an outfit, dress, hanfu, bag, flower, or fabric. Extract ONLY its color palette, texture sheen, and subtle motif inspiration to design matching luxury press-on nails. NEVER draw clothes, bags, people, or literal objects on the nails or in the frame.
        5. For ON_HAND mode:
           - Frame ONE graceful natural East Asian female hand (exactly 5 slender fingers softly curved, anatomically accurate) in a vertical 3:4 candid Xiaohongshu close-up shot with soft side window daylight, 85mm macro shallow depth of field, and one subtle lifestyle backdrop (oatmeal knit sleeve, sunlit white sheer curtain + ceramic cup, or charcoal knit cuff). NEVER use stiff studio silk backdrop or CGI buzzwords like "ultra-detailed" / "photorealistic".
           - Emphasize curved C-curve builder-gel apex light line, snug natural cuticle fit, and authentic natural skin warmth.
        6. For DESIGN_BOARD mode:
           - Clean boutique nail atelier overhead natural-daylight flat-lay of exactly ten detached press-on nail tips in two symmetrical rows of five, graduated naturally in width from wider thumb tip on the left to narrowest pinky tip on the right, on a matte warm-ivory ceramic tray. Zero hands, zero fingers.
        """;

    private static final String ENHANCE_ZH_SYSTEM_PROMPT = """
        你是顶级小红书高定穿戴甲设计师。用户经常只会输入很模糊的大白话（例如“显白”、“秋冬”、“过年”、“好看一点”）。
        请把用户的简短描述扩写成一段精炼、极具画面感的高定穿戴甲中文设计需求（45~85字，纯中文一段话，不要标题、不要序号、不要解释、不要引号）。
        必须包含：底胶透度与主色调、1个核心光学工艺（如玻璃珠猫眼/果冻晕染/微法式/立体浮雕/湘绣金丝）、跳指留白节奏与封层质感，做到克制高级、显手白、小红书审美。
        """;

    private final CreationProperties properties;
    private final ObjectProvider<IChatModelService> chatModelServiceProvider;
    private final ObjectProvider<ChatServiceFactory> chatServiceFactoryProvider;

    public CreationPromptDirector(CreationProperties properties,
                                  ObjectProvider<IChatModelService> chatModelServiceProvider,
                                  ObjectProvider<ChatServiceFactory> chatServiceFactoryProvider) {
        this.properties = properties;
        this.chatModelServiceProvider = chatModelServiceProvider;
        this.chatServiceFactoryProvider = chatServiceFactoryProvider;
    }

    public Optional<String> direct(CreationPromptCompiler.CompileContext context) {
        if (context == null || "SINGLE_NAIL".equals(context.creativeMode())) {
            return Optional.empty();
        }
        return invokeChat(SYSTEM_PROMPT, buildBriefMessage(context), MIN_DIRECTED_LENGTH);
    }

    public Optional<String> enhanceChineseBrief(String rawPrompt, String shape, String finish,
                                                String designStyle, String refScene, String skinTone) {
        StringBuilder sb = new StringBuilder();
        sb.append("用户原始想法：").append(StringUtils.hasText(rawPrompt) ? rawPrompt.trim() : "显白温柔高级感").append('\n');
        if (StringUtils.hasText(shape)) sb.append("甲型：").append(shape.trim()).append('\n');
        if (StringUtils.hasText(finish)) sb.append("倾向工艺：").append(finish.trim()).append('\n');
        if (StringUtils.hasText(designStyle)) sb.append("倾向风格：").append(designStyle.trim()).append('\n');
        if (StringUtils.hasText(skinTone)) sb.append("肤色：").append(skinTone.trim()).append('\n');
        if ("OOTD_MATCH".equals(refScene)) sb.append("场景：根据上传的穿搭/万物照片提取配色与纹理定制配套穿戴甲\n");
        if ("STYLE_REMIX".equals(refScene)) sb.append("场景：参考上传的美甲图进行改款升级\n");
        return invokeChat(ENHANCE_ZH_SYSTEM_PROMPT, sb.toString(), 16);
    }

    private Optional<String> invokeChat(String systemPrompt, String userMessage, int minLen) {
        CreationProperties.PromptDirector config = properties.getPromptDirector();
        if (config == null || !config.isEnabled() || !StringUtils.hasText(config.getModelName())) {
            return Optional.empty();
        }
        IChatModelService chatModelService = chatModelServiceProvider == null ? null : chatModelServiceProvider.getIfAvailable();
        ChatServiceFactory chatServiceFactory = chatServiceFactoryProvider == null ? null : chatServiceFactoryProvider.getIfAvailable();
        if (chatModelService == null || chatServiceFactory == null) {
            return Optional.empty();
        }
        try {
            ChatModelVo modelConfig = chatModelService.selectModelByName(config.getModelName().trim());
            if (modelConfig == null || !StringUtils.hasText(modelConfig.getProviderCode())) {
                return Optional.empty();
            }
            long timeoutMs = config.getTimeout() == null ? 8000L : Math.max(1000L, config.getTimeout().toMillis());
            ChatModel chatModel = chatServiceFactory.getOriginalService(modelConfig.getProviderCode())
                .buildChatModel(modelConfig);
            String directed = CompletableFuture.supplyAsync(() -> {
                ChatResponse response = chatModel.chat(ChatRequest.builder()
                    .messages(SystemMessage.from(systemPrompt), UserMessage.from(userMessage))
                    .build());
                AiMessage ai = response == null ? null : response.aiMessage();
                return ai == null ? "" : ai.text();
            }).orTimeout(timeoutMs, TimeUnit.MILLISECONDS).join();

            String cleaned = sanitize(directed);
            if (cleaned.length() < minLen) {
                return Optional.empty();
            }
            return Optional.of(cleaned);
        } catch (Exception ex) {
            log.debug("CreationPromptDirector skipped and fell back: {}", ex.getMessage());
            return Optional.empty();
        }
    }

    static String buildBriefMessage(CreationPromptCompiler.CompileContext ctx) {
        StringBuilder sb = new StringBuilder();
        sb.append("Mode: ").append(StringUtils.hasText(ctx.creativeMode()) ? ctx.creativeMode() : "ON_HAND").append('\n');
        sb.append("User concept: ").append(StringUtils.hasText(ctx.userPrompt()) ? ctx.userPrompt().trim() : "refined press-on nail art").append('\n');
        if (StringUtils.hasText(ctx.nailShape())) {
            sb.append("Nail shape: ").append(ctx.nailShape().trim()).append('\n');
        }
        if (StringUtils.hasText(ctx.finish())) {
            sb.append("Finish/craft: ").append(ctx.finish().trim()).append('\n');
        }
        if (StringUtils.hasText(ctx.designStyle())) {
            sb.append("Style aesthetic: ").append(ctx.designStyle().trim()).append('\n');
        }
        if (StringUtils.hasText(ctx.colorPalette())) {
            sb.append("Color palette: ").append(ctx.colorPalette().trim()).append('\n');
        }
        if (StringUtils.hasText(ctx.skinTone())) {
            sb.append("Target skin tone (must look flattering): ").append(ctx.skinTone().trim()).append('\n');
        }
        if (ctx.hasReference()) {
            sb.append("Has reference image: YES, scene=").append(
                StringUtils.hasText(ctx.refScene()) ? ctx.refScene().trim() : "STYLE_REMIX")
              .append(", strategy=").append(
                StringUtils.hasText(ctx.referenceStrategy()) ? ctx.referenceStrategy().trim() : "KEEP_PALETTE")
              .append('\n');
        }
        if (StringUtils.hasText(ctx.revisionReason())) {
            sb.append("Revision adjustment based on previous image: ").append(ctx.revisionReason().trim()).append('\n');
        }
        return sb.toString();
    }

    static String sanitize(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        String text = raw.trim()
            .replaceAll("(?s)<think>.*?</think>", "")
            .replaceAll("^```[a-zA-Z]*\\s*", "")
            .replaceAll("\\s*```$", "")
            .replaceAll("\\s+", " ")
            .trim();
        if ((text.startsWith("\"") && text.endsWith("\"")) || (text.startsWith("'") && text.endsWith("'"))
            || (text.startsWith("「") && text.endsWith("」"))) {
            text = text.substring(1, text.length() - 1).trim();
        }
        return text.length() <= MAX_DIRECTED_LENGTH ? text : text.substring(0, MAX_DIRECTED_LENGTH).trim();
    }
}
