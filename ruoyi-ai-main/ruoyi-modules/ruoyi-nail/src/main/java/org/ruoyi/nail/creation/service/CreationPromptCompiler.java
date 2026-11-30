package org.ruoyi.nail.creation.service;

import org.ruoyi.nail.creation.config.CreationProperties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Map;
import java.util.Optional;

/**
 * 美甲设计提示词编译器（小红书自然光实拍范式 + 可选 LLM 视觉导演）：
 * - ON_HAND：单手近景自然窗光实拍美学（告别僵硬双手十指棚拍塑料感）
 * - DESIGN_BOARD：工坊级十指甲片自然光哑光白瓷盘平拍
 * - SINGLE_NAIL：3D/AR 试戴专用正交白底单甲图（严格保持 90% 构图与无反光约束）
 * - 开启 prompt-director 时优先走 LLM 视觉导演转译，未配置/超时自动无缝回退到本编译器静态模板。
 */
@Component
public class CreationPromptCompiler {

    public enum Profile {
        SEEDREAM_4, SEEDREAM_4_5, SEEDREAM_5_LITE, SEEDREAM_5_PRO, SEEDREAM_5_5;

        public static Profile resolve(String modelCode, String configured) {
            if (StringUtils.hasText(configured) && !"auto".equalsIgnoreCase(configured.trim())) {
                switch (configured.trim().toLowerCase()) {
                    case "seedream-4": case "seedream4": case "4": return SEEDREAM_4;
                    case "seedream-4-5": case "seedream-4.5": case "4-5": case "4.5": return SEEDREAM_4_5;
                    case "seedream-5-lite": case "seedream5-lite": case "5-lite": case "lite": return SEEDREAM_5_LITE;
                    case "seedream-5-pro": case "seedream5-pro": case "5-pro": case "pro": return SEEDREAM_5_PRO;
                    case "seedream-5-5": case "seedream-5.5": case "5-5": case "5.5": return SEEDREAM_5_5;
                    default: break;
                }
            }
            String code = modelCode == null ? "" : modelCode.toLowerCase();
            if (code.contains("5-5") || code.contains("5.5") || code.contains("seedream-5-5")) {
                return SEEDREAM_5_5;
            }
            if (code.contains("5-0-pro") || code.contains("5.0-pro") || code.contains("seedream-5-pro")) {
                return SEEDREAM_5_PRO;
            }
            if (code.contains("5-0-lite") || code.contains("5.0-lite") || code.contains("seedream-5-lite")) {
                return SEEDREAM_5_LITE;
            }
            if (code.contains("4-5") || code.contains("4.5") || code.contains("seedream-4-5")) {
                return SEEDREAM_4_5;
            }
            return SEEDREAM_4;
        }
    }

    public record CompileContext(
        String modelCode,
        String creativeMode,
        String userPrompt,
        boolean hasReference,
        String referenceStrategy,
        String nailShape,
        String finish,
        String designStyle,
        String layoutStyle,
        String trendPreset,
        String colorPalette,
        String skinTone,
        String revisionReason,
        String refScene
    ) {
        public CompileContext(
            String modelCode, String creativeMode, String userPrompt, boolean hasReference,
            String referenceStrategy, String nailShape, String finish, String designStyle,
            String layoutStyle, String trendPreset, String colorPalette, String skinTone,
            String revisionReason) {
            this(modelCode, creativeMode, userPrompt, hasReference, referenceStrategy,
                nailShape, finish, designStyle, layoutStyle, trendPreset, colorPalette, skinTone,
                revisionReason, null);
        }
    }

    private static final Map<String, String> SHAPES = Map.ofEntries(
        Map.entry("SHORT_ALMOND", "short almond nails with a refined natural apex"),
        Map.entry("SHORT_SQUOVAL", "short squoval nails with clean balanced sidewalls"),
        Map.entry("ALMOND", "medium almond nails with elegant tapered symmetry"),
        Map.entry("SQUARE", "modern square nails with precise straight edges"),
        Map.entry("COFFIN", "medium coffin nails with a slim architectural silhouette"),
        Map.entry("ROUND", "soft round nails with a gentle even curve"),
        Map.entry("STILETTO", "dramatic stiletto nails with a sharp elongated point"),
        Map.entry("LIPSTICK", "lipstick nails with an asymmetric angular tip"));

    private static final Map<String, String> FINISHES = Map.ofEntries(
        Map.entry("VELVET_CAT_EYE", "multi-dimensional velvet magnetic cat-eye gel with a luminous shifting glass-bead halo"),
        Map.entry("JELLY", "translucent syrup-like jelly gel with buildable watery depth showing soft natural nail warmth underneath"),
        Map.entry("CHROME", "finely milled mirror chrome with crisp liquid-metal reflection"),
        Map.entry("MICRO_FRENCH", "ultra-thin precision micro-French tip detailing over a sheer milky base"),
        Map.entry("AURA", "layered airbrushed blush aura haze with seamless watercolor-like diffusion"),
        Map.entry("SCULPTED_GEL", "delicate translucent 3D sculpted gel relief with realistic crystal-clear thickness"),
        Map.entry("GLOSSY_GEL", "glass-like salon builder gel with curved crystal top coat and clean window highlight"),
        Map.entry("FRENCH_TIP", "clean classic French tip with a crisp delicate smile line"),
        Map.entry("MILK_BATH", "milky translucent milk-bath gel base with delicate suspended floral or pearl flecks"),
        Map.entry("OMBRE", "smooth two-tone ombre gradient with seamless natural tonal blending"),
        Map.entry("GLITTER", "fine crystal micro-shimmer and subtle scattered sparkle catching natural daylight"),
        Map.entry("PEARL", "delicate miniature pearl accents and soft iridescent mother-of-pearl sheen"));

    private static final Map<String, String> STYLES = Map.ofEntries(
        Map.entry("QUIET_LUXURY", "quiet luxury aesthetic, restrained craftsmanship, effortless understated elegance"),
        Map.entry("KOREAN_CLEAR", "contemporary Korean sheer nail art, airy negative space, luminous dewy layers"),
        Map.entry("RUNWAY", "modern boutique editorial direction, distinctive yet highly wearable"),
        Map.entry("FUTURISTIC", "refined futuristic minimalism, clean liquid-silver accents, optical depth"),
        Map.entry("ROMANTIC", "soft modern romantic aesthetic, fine botanical or silk-ribbon micro linework"),
        Map.entry("SWEET_COOL", "polished sweet-cool contrast, delicate metallic or sculptural accents balanced by sheer clarity"),
        Map.entry("MINIMALIST", "clean Japanese-Korean minimalism, generous translucent space, one quiet focal accent"),
        Map.entry("Y2K", "chic Y2K nostalgia, liquid chrome starlight and translucent candy-gloss tones"),
        Map.entry("COQUETTE", "soft coquette charm, delicate miniature bows, pearls and sheer blush layers"),
        Map.entry("OLD_MONEY", "understated old-money polish, refined muted neutrals, subtle glossy luster"),
        Map.entry("DOPAMINE", "fresh joyful dopamine color harmony, crystal-clear vibrant gel saturation"),
        Map.entry("MORANDI", "muted Morandi palette, dusty desaturated elegance, calm soft tonal harmony"));

    private static final Map<String, String> LAYOUTS = Map.ofEntries(
        Map.entry("UNIFIED", "a coherent manicure with one disciplined unified design language"),
        Map.entry("TWO_ACCENTS", "a balanced manicure featuring one to two intentional hero accent nails paired with complementary subtle nails"),
        Map.entry("MICRO_FRENCH_LAYOUT", "a consistent micro-French rhythm with one delicate accent variation"),
        Map.entry("MISMATCHED", "a curated artistic mismatched set where each nail varies slightly while palette and gel finish stay cohesive"));

    private static final Map<String, String> TRENDS = Map.ofEntries(
        Map.entry("ROSE_VELVET", "rose velvet cat-eye with champagne micro-metal edging"),
        Map.entry("SEA_GLASS", "translucent sea-glass blue jelly layered with watery chrome reflections"),
        Map.entry("BUTTER_MICRO_FRENCH", "butter-yellow micro French over a sheer milky base"),
        Map.entry("MIXED_METAL", "mixed-metal manicure using controlled silver and warm gold details"),
        Map.entry("AURORA_MAGNETIC", "aurora magnetic gel with violet, blue and silver optical shifts"),
        Map.entry("KOREAN_SYRUP", "Korean syrup and blush nails with translucent tonal layering"),
        Map.entry("JADE_CAT_EYE", "jade-green glass bead cat-eye with deep crystal light"),
        Map.entry("MINT_FRENCH", "mint micro French over a cool sheer base"),
        Map.entry("LACE_NAILS", "white lace detailing over a nude milky base, delicate and romantic"),
        Map.entry("REVERSE_FRENCH", "reverse French half-moon with a deep cuticle arch"),
        Map.entry("LEOPARD_PRINT", "refined leopard print accents, muted and unexpectedly chic"),
        Map.entry("METALLIC_FRENCH", "metallic French tips with bands of silver or plum cat-eye"),
        Map.entry("MILKY_WHITE", "milky white moonlight nails, glossy and luminous"),
        Map.entry("SUNSET_OMBRE", "sunset ombre with a warm coral-to-lavender gradient"));

    private static final Map<String, String> TONES = Map.ofEntries(
        Map.entry("QUIET_LUXURY", "Natural understated quiet-luxury color grading, soft daylight sheen, effortless high-taste lifestyle feel. "),
        Map.entry("KOREAN_CLEAR", "Airy contemporary Korean beauty-diary color grading, dewy luminous gel layers, clean translucent depth. "),
        Map.entry("RUNWAY", "Crisp boutique lookbook color grading, refined contrast, modern wearable polish. "),
        Map.entry("FUTURISTIC", "Cool crisp daylight color grading, clean liquid-metal reflections, minimal optical clarity. "),
        Map.entry("ROMANTIC", "Soft sunlit romantic color grading, tender airy highlights, delicate warmth. "),
        Map.entry("SWEET_COOL", "Clean sweet-cool editorial color grading, crisp silvery glint balanced by soft translucent skin light. "),
        Map.entry("MINIMALIST", "Calm clean minimalist color grading, airy daylight, refined negative space. "),
        Map.entry("Y2K", "Fresh luminous Y2K snapshot color grading, glossy candy sparkle and chrome glint. "),
        Map.entry("COQUETTE", "Soft milky daylight color grading, dreamy delicate blush glow. "),
        Map.entry("OLD_MONEY", "Warm natural daylight color grading, muted sophisticated neutrals, timeless luster. "),
        Map.entry("DOPAMINE", "Bright crisp sunny daylight color grading, juicy crystal-clear gel color pop. "),
        Map.entry("MORANDI", "Soft desaturated Morandi daylight color grading, calm refined harmony. "));

    private static final Map<String, String> LIFESTYLE_SCENES = Map.ofEntries(
        Map.entry("SWEET_COOL", "relaxed fingers resting lightly against a dark-gray or silver-toned knit sleeve in creamy bokeh"),
        Map.entry("Y2K", "relaxed fingers lightly holding a frosted glass iced drink with soft dappled window light in creamy bokeh"),
        Map.entry("FUTURISTIC", "relaxed fingers poised near a minimalist cool brushed-stone surface in soft diffused daylight"),
        Map.entry("QUIET_LUXURY", "relaxed fingers resting naturally beside an oatmeal cashmere knit cuff in warm sunlit bokeh"),
        Map.entry("OLD_MONEY", "relaxed fingers resting gently beside a cream linen sleeve on a sunlit café table in creamy bokeh"),
        Map.entry("KOREAN_CLEAR", "relaxed fingers gently curled near a sunlit white sheer curtain and porcelain cup in airy bokeh"));

    private final CreationProperties properties;
    private final CreationPromptDirector promptDirector;
    private final NailPromptEnricher promptEnricher;

    public CreationPromptCompiler(CreationProperties properties) {
        this(properties, (CreationPromptDirector) null, new NailPromptEnricher());
    }

    @Autowired
    public CreationPromptCompiler(CreationProperties properties,
                                  ObjectProvider<CreationPromptDirector> promptDirectorProvider,
                                  ObjectProvider<NailPromptEnricher> promptEnricherProvider) {
        this(properties,
            promptDirectorProvider.getIfAvailable(),
            promptEnricherProvider.getIfAvailable(NailPromptEnricher::new));
    }

    CreationPromptCompiler(CreationProperties properties, CreationPromptDirector promptDirector) {
        this(properties, promptDirector, new NailPromptEnricher());
    }

    CreationPromptCompiler(CreationProperties properties, CreationPromptDirector promptDirector,
                           NailPromptEnricher promptEnricher) {
        this.properties = properties;
        this.promptDirector = promptDirector;
        this.promptEnricher = promptEnricher == null ? new NailPromptEnricher() : promptEnricher;
    }

    /** Keep other modes on their configured version while tracing the single-nail revision. */
    public String templateVersion(String creativeMode) {
        String version = properties.getPromptTemplateVersion();
        return "SINGLE_NAIL".equals(creativeMode) ? version + "-single-nail-v2" : version;
    }

    public String compile(String modelCode, String creativeMode, String userPrompt, boolean hasReference,
                          String referenceStrategy, String nailShape, String finish, String designStyle,
                          String layoutStyle, String trendPreset, String colorPalette) {
        return compile(new CompileContext(modelCode, creativeMode, userPrompt, hasReference, referenceStrategy,
            nailShape, finish, designStyle, layoutStyle, trendPreset, colorPalette, null, null));
    }

    public String compile(CompileContext context) {
        if (context == null) {
            return "";
        }
        if (promptDirector != null && !"SINGLE_NAIL".equals(context.creativeMode())) {
            Optional<String> directed = promptDirector.direct(context);
            if (directed.isPresent()) {
                return directed.get();
            }
        }
        return compileStatic(context);
    }

    String compileStatic(CompileContext ctx) {
        String creativeMode = StringUtils.hasText(ctx.creativeMode()) ? ctx.creativeMode().trim() : "ON_HAND";
        Profile profile = Profile.resolve(ctx.modelCode(), properties.getPromptProfile());
        if ("SINGLE_NAIL".equals(creativeMode)) {
            String material = valueOrFallback(FINISHES, ctx.finish(), "GLOSSY_GEL");
            if (FINISHES.get("GLOSSY_GEL").equals(material)) {
                material = "glossy salon gel with restrained fine edge highlights and unobscured base color and motif";
            }
            return "Exactly one isolated press-on nail in a tight full-subject close-up, its longest dimension occupies approximately 90 percent of the corresponding image dimension. "
                + "Front-facing orthographic texture reference, upright and centered, plain uniform white background, entire nail contour visible with only a narrow safe margin at both ends. "
                + "Even diffuse illumination and crisp full-surface focus; no broad white glare bands across the nail artwork. "
                + "Primary design concept: " + (ctx.userPrompt() == null ? "" : ctx.userPrompt().trim()) + ". "
                + "Nail shape: " + valueOrFallback(SHAPES, ctx.nailShape(), "SHORT_ALMOND") + ". "
                + "Material: " + material + ". "
                + "Palette: " + (ctx.colorPalette() == null ? "" : ctx.colorPalette()) + ". "
                + "Preserve the requested nail proportions and shape; achieve this framing by camera scale, never by stretching or widening the nail. Keep the tip, sidewalls and rounded cuticle edge fully inside the frame. "
                + "Use even neutral diffuse studio illumination, crisp full-surface focus and clearly resolved fine motif lines and material detail. "
                + "Preserve the selected material effect, but keep reflections restrained and away from decorative detail; avoid broad white glare bands that obscure the pattern. "
                + "No depth-of-field blur, soft focus, excessive empty background, clipped edges, hands, fingers, packaging, text, watermark, multiple nails or overlapping objects.";
        }
        StringBuilder prompt = new StringBuilder();
        if ("DESIGN_BOARD".equals(creativeMode)) {
            prompt.append(boardPreamble(profile));
        } else {
            prompt.append(onHandPreamble(profile, ctx.designStyle(), ctx.skinTone()));
        }
        if (ctx.hasReference()) {
            prompt.append(referenceInstruction(ctx.referenceStrategy(), ctx.refScene()));
        }
        // 创作描述是整张图的主角，必须靠前置放；对过短/模糊的口语输入自动补全视觉配方，防止生成平庸纯色甲
        if (StringUtils.hasText(ctx.userPrompt())) {
            String enriched = promptEnricher.enrichForPrompt(ctx.userPrompt(), ctx.finish(), ctx.designStyle(), ctx.refScene());
            prompt.append("Primary design concept: ").append(enriched).append(". ");
        } else if (ctx.hasReference()) {
            String enriched = promptEnricher.enrichForPrompt("", ctx.finish(), ctx.designStyle(), ctx.refScene());
            prompt.append("Primary design concept: ").append(enriched).append(". ");
        }
        if (StringUtils.hasText(ctx.revisionReason())) {
            prompt.append("Specific revision adjustment: ").append(ctx.revisionReason().trim()).append(". ");
        }
        prompt.append("Nail shape: ").append(valueOrFallback(SHAPES, ctx.nailShape(), "SHORT_ALMOND")).append(". ");
        String finishDesc = optionalValue(FINISHES, ctx.finish());
        if (finishDesc != null) {
            prompt.append("Material execution: ").append(finishDesc).append(". ");
        }
        String styleDesc = optionalValue(STYLES, ctx.designStyle());
        if (styleDesc != null) {
            prompt.append("Art direction: ").append(styleDesc).append(". ");
        }
        String layoutDesc = optionalValue(LAYOUTS, ctx.layoutStyle());
        if (layoutDesc != null) {
            prompt.append("Set composition: ").append(layoutDesc).append(". ");
        }
        String trendDesc = optionalValue(TRENDS, ctx.trendPreset());
        if (trendDesc != null) {
            prompt.append("Trend direction: ").append(trendDesc).append(". ");
        }
        if (StringUtils.hasText(ctx.colorPalette())) {
            prompt.append("Color palette: ").append(ctx.colorPalette().trim()).append(". ");
        }
        prompt.append(closing(profile, creativeMode));
        if (!"DESIGN_BOARD".equals(creativeMode)) {
            String tone = optionalValue(TONES, ctx.designStyle());
            if (tone != null) {
                prompt.append(tone);
            }
        }
        return prompt.toString();
    }

    /**
     * Phase 2 两阶段“先甲片板 → 再真实上手”的 Stage 2 融合提示词：
     * - 图 1 固定为 Stage 1 生成的高精十指甲片设计板（锁定全部纹样、渐变、猫眼与立体雕花细节）
     * - 可选图 2 为纯裸素甲实拍母版，或用户上传的「自己真手照片」（isUserRealHand=true 时严格锁死用户本人手型与背景）
     */
    public String compileBoardToHand(CompileContext ctx, boolean hasStyleAnchor) {
        return compileBoardToHand(ctx, hasStyleAnchor, false);
    }

    public String compileBoardToHand(CompileContext ctx, boolean hasHandAnchor, boolean isUserRealHand) {
        String designStyle = ctx == null ? null : ctx.designStyle();
        String skinTone = ctx == null ? null : ctx.skinTone();
        String scene = LIFESTYLE_SCENES.getOrDefault(designStyle == null ? "" : designStyle,
            "relaxed fingers resting gently beside a soft cream knit sleeve near a sunlit window in creamy bokeh");
        String skinDesc = mapSkinTone(skinTone);
        String shapeDesc = valueOrFallback(SHAPES, ctx == null ? null : ctx.nailShape(), "ALMOND");

        StringBuilder sb = new StringBuilder();
        if (isUserRealHand && hasHandAnchor) {
            sb.append("Authentic real-life manicure try-on photograph of the EXACT real person's hand from the second reference image, ")
                .append("preserving their exact finger proportions, skin tone, pose, clothing, lighting direction and background completely unchanged, ")
                .append("while seamlessly wearing the exact handcrafted press-on nail set shown in the first reference image. ");
        } else {
            sb.append("Candid Xiaohongshu viral beauty close-up photograph of one graceful natural East Asian female hand (")
                .append(skinDesc)
                .append("), anatomically accurate with exactly five slender fingers softly curved, ")
                .append(scene)
                .append(", wearing the exact handcrafted press-on nail set shown in the first reference image. ");
            if (hasHandAnchor) {
                sb.append("Use the second reference image strictly for natural hand pose, authentic window daylight, realistic skin texture and creamy lifestyle bokeh, while completely replacing the bare nails with the exact nail art design from the first reference image. ");
            }
        }
        sb.append("Faithfully transfer every motif, fine linework, translucent gel gradient, magnetic cat-eye halo, pearl or sculpted relief detail from the first reference nail board onto each finger with coherent hero-accent placement. ");
        if (ctx != null && StringUtils.hasText(ctx.userPrompt())) {
            sb.append("Design fidelity anchor: ").append(ctx.userPrompt().trim()).append(". ");
        }
        sb.append("Nail shape: ").append(shapeDesc).append(". ");
        sb.append("Realistic curved C-curve salon builder-gel apex catching a clean elongated natural light reflection matching the hand photo lighting, ")
            .append("translucent gel edge depth, snug natural cuticle fit with zero floating sticker edges, ")
            .append("subtle authentic skin shadows between fingers, true-to-life candid photography, no text, no watermark.");
        return sb.toString();
    }

    /** 一句话定点微调：基于上一张 10 指设计板做局部调整，保持整体风格与构图稳定。 */
    public String compileRefineBoard(CompileContext ctx, String refineNote) {
        String shapeDesc = valueOrFallback(SHAPES, ctx == null ? null : ctx.nailShape(), "ALMOND");
        StringBuilder sb = new StringBuilder();
        sb.append(boardPreamble(Profile.SEEDREAM_5_5));
        sb.append("Edit the handcrafted press-on nail set from the reference nail design board while keeping its overall composition, tray framing and cohesive salon craftsmanship intact. ");
        sb.append("Apply ONLY this specific user refinement clearly and tastefully: ").append(refineNote.trim()).append(". ");
        if (ctx != null && StringUtils.hasText(ctx.userPrompt())) {
            sb.append("Original design theme: ").append(ctx.userPrompt().trim()).append(". ");
        }
        sb.append("Target nail shape: ").append(shapeDesc).append(". ");
        sb.append(closing(Profile.SEEDREAM_5_5, "DESIGN_BOARD"));
        return sb.toString();
    }

    /**
     * Doubao-Seedream-5.5 专属：原生 RGBA 透明底 10 指免抠穿戴甲素材（适用于电商主图合成、AR 贴片、3D 贴图与 DIY 画布）。
     */
    public String compileTransparentBoard(CompileContext ctx) {
        String shapeDesc = valueOrFallback(SHAPES, ctx == null ? null : ctx.nailShape(), "ALMOND");
        String finishDesc = optionalValue(FINISHES, ctx == null ? null : ctx.finish());
        String styleDesc = optionalValue(STYLES, ctx == null ? null : ctx.designStyle());
        String enriched = promptEnricher.enrichForPrompt(
            ctx == null ? "" : ctx.userPrompt(),
            ctx == null ? null : ctx.finish(),
            ctx == null ? null : ctx.designStyle(),
            ctx == null ? null : ctx.refScene());

        StringBuilder sb = new StringBuilder();
        sb.append("Complete set of exactly ten detached handcrafted press-on nails arranged cleanly in two symmetrical horizontal rows of five ")
            .append("(each row naturally graduated in width from wider thumb tip on the left to narrowest pinky tip on the right), ")
            .append("isolated on a 100% fully transparent background with crisp clean alpha cutout edges. ");
        if (ctx != null && ctx.hasReference()) {
            sb.append("Faithfully extract and preserve the exact nail design, colors, gel translucency and micro-details from the reference image onto these ten isolated nails. ");
        }
        sb.append("Primary design concept: ").append(enriched).append(". ");
        sb.append("Nail shape: ").append(shapeDesc).append(". ");
        if (finishDesc != null) {
            sb.append("Material execution: ").append(finishDesc).append(". ");
        }
        if (styleDesc != null) {
            sb.append("Art direction: ").append(styleDesc).append(". ");
        }
        sb.append("Studio-crisp overhead macro lighting, realistic curved salon builder-gel C-curve sheen, rich translucent depth, ")
            .append("NO ceramic tray, NO display stand, NO drop shadow, NO background surface, NO hands, NO text, NO watermark, fully isolated transparent cutout PNG.");
        return sb.toString();
    }

    /**
     * Doubao-Seedream-5.5 专属：小红书高定种草/晒单海报（发挥 5.5 强中文小字排版与多图融合，支持后续一键拆层改字）。
     */
    public String compileXiaohongshuPoster(CompileContext ctx, String title, String subtitle, String shapeLabel) {
        String safeTitle = StringUtils.hasText(title) ? title.trim() : "高定手工穿戴甲";
        String safeSub = StringUtils.hasText(subtitle) ? subtitle.trim() : "LUMI ATELIER · 显白自然光实拍";
        String safeShape = StringUtils.hasText(shapeLabel) ? shapeLabel.trim() : "定制甲型";
        String styleDesc = optionalValue(STYLES, ctx == null ? null : ctx.designStyle());

        StringBuilder sb = new StringBuilder();
        sb.append("Minimalist boutique nail lookbook editorial poster (3:4 vertical layout) featuring the press-on nail photograph from the reference image as the focal hero, ")
            .append("keeping the manicure, hand, lighting and natural luxury photography completely unchanged. ");
        sb.append("Add clean, refined editorial typography with generous whitespace and zero visual clutter: ")
            .append("top-left elegant Chinese serif headline \"").append(safeTitle).append("\", ")
            .append("below it a subtle tasteful subtitle \"").append(safeSub).append("\", ")
            .append("and a minimal pill tag at the bottom corner reading \"").append(safeShape).append("\". ");
        if (styleDesc != null) {
            sb.append("Editorial aesthetic: ").append(styleDesc).append(". ");
        }
        sb.append("Every Chinese character must be crystal-sharp, accurately spelled, well-spaced, high-contrast and cleanly separated from the hand and nails so text layers are effortless to edit later.");
        return sb.toString();
    }

    private String onHandPreamble(Profile profile, String designStyle, String skinTone) {
        String scene = LIFESTYLE_SCENES.getOrDefault(designStyle == null ? "" : designStyle,
            "relaxed fingers resting gently beside a soft cream knit sleeve near a sunlit window in creamy bokeh");
        String skinDesc = mapSkinTone(skinTone);
        return switch (profile) {
            case SEEDREAM_5_5, SEEDREAM_5_PRO -> "Candid Xiaohongshu beauty close-up photo of one graceful natural East Asian female hand (" + skinDesc + "), anatomically accurate with slender fingers softly curved, " + scene + ", the handcrafted press-on manicure fills the vertical close-up frame as the hero subject. ";
            case SEEDREAM_5_LITE -> "Candid natural-light close-up nail photo of one graceful East Asian female hand (" + skinDesc + "), realistic anatomy, " + scene + ", the manicure is the clear hero subject. ";
            case SEEDREAM_4_5 -> "Authentic candid close-up beauty photo of one graceful natural East Asian female hand (" + skinDesc + "), slender relaxed fingers, " + scene + ", the manicure dominates the frame. ";
            default -> "Natural-light candid macro beauty photograph of one graceful East Asian female hand (" + skinDesc + "), anatomically accurate relaxed pose, " + scene + ", manicure is the dominant hero subject. ";
        };
    }

    private String boardPreamble(Profile profile) {
        return switch (profile) {
            case SEEDREAM_5_5, SEEDREAM_5_PRO -> "Boutique nail atelier design board, exactly ten detached handcrafted press-on nail tips arranged neatly in two symmetrical rows of five (each row graduated naturally in width from wider thumb tip on the left to narrowest pinky tip on the right) on a matte warm-ivory ceramic tray, clean overhead natural-daylight flat-lay, every nail fully visible and tack-sharp. ";
            case SEEDREAM_5_LITE -> "Boutique nail design board, exactly ten press-on nail tips in two even rows of five with graduated thumb-to-pinky widths on a clean matte ivory tray, even natural daylight. ";
            case SEEDREAM_4_5 -> "Boutique nail design board, exactly ten detached press-on nail tips laid flat in two even rows of five with graduated thumb-to-pinky widths on a matte warm-ivory ceramic surface, overhead macro shot, every nail equally sharp. ";
            default -> "Professional nail design board, exactly ten detached press-on nail tips laid flat in two even rows of five with graduated thumb-to-pinky widths on a clean matte ivory surface, top-down natural-daylight macro photography, every nail fully visible and sharp. ";
        };
    }

    private String closing(Profile profile, String creativeMode) {
        if ("DESIGN_BOARD".equals(creativeMode)) {
            return "Soft diffused natural daylight from the side, crisp curved glass-like builder-gel C-curve highlights, realistic translucent gel depth, precise sidewalls and fine micro-craftsmanship in tack-sharp focus, true-to-life color, no hands, no text, no watermark. ";
        }
        return switch (profile) {
            case SEEDREAM_5_5, SEEDREAM_5_PRO -> "Soft natural side window daylight, realistic curved C-curve salon builder-gel apex catching a crisp elongated window reflection line, translucent gel depth, snug natural cuticle fit, clean sidewalls, subtle ambient shadows between fingers, authentic 85mm macro shallow depth of field, natural skin warmth, true-to-life candid color grading, no text, no watermark. ";
            case SEEDREAM_5_LITE -> "Soft natural window light from the side, crisp curved gel apex highlights, tidy cuticles, realistic gel depth, shallow depth of field, true-to-life natural color, no text, no watermark. ";
            case SEEDREAM_4_5 -> "Soft natural side window daylight, curved glass-like top coat highlights, clean sidewalls and cuticles, realistic translucent gel depth, macro shallow depth of field, accurate natural color, no text, no watermark. ";
            default -> "Soft natural side daylight, salon-feasible micro-craftsmanship, tidy cuticle margin, clean sidewalls, realistic translucent gel thickness, crisp curved highlights, natural shallow depth of field, true-to-life color, no text, no watermark. ";
        };
    }

    private String referenceInstruction(String strategy, String refScene) {
        if ("OOTD_MATCH".equals(refScene)) {
            return "The reference image shows an outfit, fabric, accessory or botanical inspiration — extract ONLY its color palette, texture sheen and subtle artistic motif essence to design a matching luxury press-on nail set; NEVER draw clothing, bags, people or literal objects into the nail image. ";
        }
        if ("STYLE_REMIX".equals(refScene)) {
            return switch (strategy == null ? "KEEP_PALETTE" : strategy) {
                case "KEEP_LAYOUT" -> "Use the reference nail photo's layout rhythm and motif placement while completely discarding any watermarks, text, cluttered background or original hands, upgrading into a clean salon-realistic set with the requested adjustments. ";
                case "KEEP_TEXTURE" -> "Extract the dominant gel optical texture and finish from the reference nail photo while discarding any watermarks or background clutter, creating a fresh elevated palette and composition. ";
                case "REINTERPRET" -> "Use the reference nail photo purely as mood inspiration, discarding any watermarks or messy background, and create an elevated original reinterpretation. ";
                default -> "Use the reference nail photo for its color relationships, translucent finish and craft mood while completely discarding any watermarks, text, messy background or original hands; redesign into a refined salon-realistic set. ";
            };
        }
        return switch (strategy == null ? "REINTERPRET" : strategy) {
            case "KEEP_PALETTE" -> "Use the reference image for its color relationships, translucent finish and craft mood; redesign the nail composition into a fresh elevated set. ";
            case "KEEP_LAYOUT" -> "Preserve the reference image's nail-to-nail layout rhythm, hand angle and visual balance while refining the requested details, colors and salon gel optics. ";
            case "KEEP_TEXTURE" -> "Preserve the reference image's dominant gel material and optical texture while creating a fresh palette and nail-to-nail composition. ";
            default -> "Treat the reference image as visual atmosphere and inspiration; produce an original elevated salon-realistic reinterpretation, never a stiff copy. ";
        };
    }

    private static String mapSkinTone(String skinTone) {
        if (!StringUtils.hasText(skinTone)) {
            return "fair natural healthy skin";
        }
        String s = skinTone.trim();
        if (s.contains("冷白")) return "fair cool porcelain skin";
        if (s.contains("黄一白") || s.contains("暖白")) return "fair warm ivory skin";
        if (s.contains("黄二白") || s.contains("自然")) return "warm natural light-medium skin";
        if (s.contains("小麦") || s.contains("健康")) return "warm sun-kissed healthy skin";
        return "natural healthy skin flattering " + s;
    }

    private static String valueOrFallback(Map<String, String> values, String key, String fallback) {
        if (key != null && values.containsKey(key)) {
            return values.get(key);
        }
        return values.get(fallback);
    }

    private static String optionalValue(Map<String, String> values, String key) {
        if (!StringUtils.hasText(key)) {
            return null;
        }
        return values.get(key.trim());
    }
}
