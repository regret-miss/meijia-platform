package org.ruoyi.nail.creation.service;

import lombok.extern.slf4j.Slf4j;
import org.ruoyi.nail.creation.config.CreationProperties;
import org.ruoyi.nail.creation.provider.ChatGatewayImageProvider;
import org.ruoyi.nail.creation.provider.GeneratedImage;
import org.ruoyi.nail.creation.provider.GenerationCommand;
import org.ruoyi.nail.creation.provider.ImageGenerationProvider;
import org.ruoyi.nail.creation.provider.ProviderUnavailableException;
import org.ruoyi.nail.creation.provider.VolcengineImageProvider;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.*;
import java.util.concurrent.*;

/**
 * Phase 2+ 高阶生图编排管线：
 * - FAST：单步 3:4 小红书自然光实拍（含双层提示词增强 + 甲型匹配纯裸母版）
 * - STUDIO_2STAGE：两阶段“先甲片板 → 再真实上手”，支持渐进进度回调（第 15s 先出 10 指设计板）、
 *   3 类图生图场景（来图改款 / 穿搭万物配色 / 上传用户真手照直接 AI 试戴）与一句话定点微调
 * - BEST_OF_N：并发多候选生成 + 可选 VLM 视觉质检自动择优与废片重试
 */
@Slf4j
@Service
public class CreationPipelineService {

    public enum PipelineMode {
        FAST,
        STUDIO_2STAGE,
        BEST_OF_N;

        public static PipelineMode resolve(String raw) {
            if (!StringUtils.hasText(raw)) {
                return FAST;
            }
            String upper = raw.trim().toUpperCase(Locale.ROOT);
            if ("STUDIO_2STAGE".equals(upper) || "TWO_STAGE".equals(upper) || "BOARD_TO_HAND".equals(upper)) {
                return STUDIO_2STAGE;
            }
            if ("BEST_OF_N".equals(upper) || "MULTI".equals(upper) || "QUALITY".equals(upper)) {
                return BEST_OF_N;
            }
            return FAST;
        }
    }

    public enum ModelTier {
        SEEDREAM_5_5,
        SEEDREAM_5_0_PRO,
        HYBRID_PRO_55;

        public static ModelTier resolve(String raw) {
            if (!StringUtils.hasText(raw)) {
                return SEEDREAM_5_5;
            }
            String upper = raw.trim().toUpperCase(Locale.ROOT);
            if ("SEEDREAM_5_0_PRO".equals(upper) || "5.0_PRO".equals(upper) || "PRO".equals(upper)
                || upper.contains("5-0-PRO")) {
                return SEEDREAM_5_0_PRO;
            }
            if ("HYBRID_PRO_55".equals(upper) || "HYBRID".equals(upper) || "PRO_55".equals(upper)) {
                return HYBRID_PRO_55;
            }
            return SEEDREAM_5_5;
        }
    }

    @FunctionalInterface
    public interface ProgressListener {
        ProgressListener NOOP = (stage, boardImage, boardPrompt) -> { };
        void onStage(String stage, GeneratedImage boardImage, String boardPrompt);
    }

    public record PipelineRequest(
        String tenantId,
        String userPrompt,
        String creativeMode,
        String aspectRatio,
        String nailShape,
        String finish,
        String designStyle,
        String colorPalette,
        String skinTone,
        String refStrategy,
        String userRefDataUri,
        PipelineMode pipelineMode,
        String preferredProvider,
        String preferredModel,
        int candidateCount,
        String refScene,
        String userHandDataUri,
        String baseBoardDataUri,
        String refineNote,
        String modelTier,
        boolean transparentBackground,
        String posterTitle,
        String posterSubtitle,
        String shapeLabel
    ) {
        public PipelineRequest(
            String tenantId, String userPrompt, String creativeMode, String aspectRatio,
            String nailShape, String finish, String designStyle, String colorPalette,
            String skinTone, String refStrategy, String userRefDataUri,
            PipelineMode pipelineMode, String preferredProvider, String preferredModel,
            int candidateCount, String refScene, String userHandDataUri,
            String baseBoardDataUri, String refineNote) {
            this(tenantId, userPrompt, creativeMode, aspectRatio, nailShape, finish, designStyle,
                colorPalette, skinTone, refStrategy, userRefDataUri, pipelineMode, preferredProvider,
                preferredModel, candidateCount, refScene, userHandDataUri, baseBoardDataUri, refineNote,
                null, false, null, null, null);
        }

        public PipelineRequest(
            String tenantId, String userPrompt, String creativeMode, String aspectRatio,
            String nailShape, String finish, String designStyle, String colorPalette,
            String skinTone, String refStrategy, String userRefDataUri,
            PipelineMode pipelineMode, String preferredProvider, String preferredModel,
            int candidateCount) {
            this(tenantId, userPrompt, creativeMode, aspectRatio, nailShape, finish, designStyle,
                colorPalette, skinTone, refStrategy, userRefDataUri, pipelineMode, preferredProvider,
                preferredModel, candidateCount, null, null, null, null, null, false, null, null, null);
        }
    }

    public record CandidateArtifact(
        GeneratedImage image,
        String modelUsed,
        CreationQualityJudge.QualityVerdict verdict
    ) { }

    public record PipelineResult(
        GeneratedImage primaryImage,
        GeneratedImage boardImage,
        List<CandidateArtifact> candidates,
        String primaryPrompt,
        String boardPrompt,
        String providerUsed,
        String modelUsed,
        String pipelineMode,
        CreationQualityJudge.QualityVerdict qualityVerdict
    ) { }

    private final CreationProperties properties;
    private final CreationPromptCompiler promptCompiler;
    private final StyleAnchorLibrary styleAnchorLibrary;
    private final CreationQualityJudge qualityJudge;
    private final Map<String, ImageGenerationProvider> providerMap;
    private final ExecutorService candidatePool;

    public CreationPipelineService(CreationProperties properties,
                                   CreationPromptCompiler promptCompiler,
                                   StyleAnchorLibrary styleAnchorLibrary,
                                   CreationQualityJudge qualityJudge,
                                   List<ImageGenerationProvider> providers) {
        this.properties = properties;
        this.promptCompiler = promptCompiler;
        this.styleAnchorLibrary = styleAnchorLibrary;
        this.qualityJudge = qualityJudge;
        this.providerMap = new LinkedHashMap<>();
        if (providers != null) {
            for (ImageGenerationProvider p : providers) {
                this.providerMap.put(p.providerCode(), p);
            }
        }
        this.candidatePool = Executors.newFixedThreadPool(4, r -> {
            Thread t = new Thread(r, "nail-pipeline-");
            t.setDaemon(true);
            return t;
        });
    }

    public PipelineResult execute(PipelineRequest request) {
        return execute(request, ProgressListener.NOOP);
    }

    public PipelineResult execute(PipelineRequest request, ProgressListener listener) {
        ProgressListener safeListener = listener == null ? ProgressListener.NOOP : listener;
        String creativeMode = StringUtils.hasText(request.creativeMode()) ? request.creativeMode().trim() : "ON_HAND";
        if ("TRANSPARENT_BOARD".equals(creativeMode)) {
            return executeTransparentBoard(request, safeListener);
        }
        if ("XHS_POSTER".equals(creativeMode)) {
            return executeXiaohongshuPoster(request, safeListener);
        }

        PipelineMode mode = request.pipelineMode() == null ? PipelineMode.FAST : request.pipelineMode();
        // 上传了用户真手照、或处于“一句话微调”或“来图改款/穿搭万物”时，默认自动升级到两阶段以保证最高稳定度
        boolean forceTwoStage = "ON_HAND".equals(creativeMode)
            && (StringUtils.hasText(request.userHandDataUri())
                || (StringUtils.hasText(request.baseBoardDataUri()) && StringUtils.hasText(request.refineNote()))
                || "OOTD_MATCH".equals(request.refScene()));
        if (forceTwoStage && mode == PipelineMode.FAST) {
            mode = PipelineMode.STUDIO_2STAGE;
        }

        ImageGenerationProvider provider = resolveProvider(request.preferredProvider());
        ModelTier tier = ModelTier.resolve(request.modelTier());
        String stage1Model = resolveStageModel(provider.providerCode(), request.preferredModel(), tier, false);
        String stage2Model = resolveStageModel(provider.providerCode(), request.preferredModel(), tier, true);

        if (mode == PipelineMode.STUDIO_2STAGE && "ON_HAND".equals(creativeMode)) {
            return executeTwoStage(request, provider, stage1Model, stage2Model, safeListener);
        }
        if (mode == PipelineMode.BEST_OF_N) {
            int count = Math.max(2, Math.min(3, request.candidateCount() > 0
                ? request.candidateCount()
                : properties.getQualityGate().getDefaultCandidates()));
            return executeBestOfN(request, provider, stage1Model, count, safeListener);
        }
        return executeSinglePass(request, provider, stage1Model, safeListener);
    }

    /**
     * Doubao-Seedream-5.5 专属：一键图层拆分（把 10 指设计板拆成 10 片独立透明底 PNG + 工艺说明，或把海报拆成可改字图层）。
     */
    public VolcengineImageProvider.LayerDecomposeResult decomposeLayers(
        String imageDataUri, String prompt, int maxImages, boolean textRecognition) {
        ImageGenerationProvider p = providerMap.get(VolcengineImageProvider.PROVIDER_CODE);
        if (!(p instanceof VolcengineImageProvider volc)) {
            throw new ProviderUnavailableException("volcengine Seedream 5.5 provider is not available");
        }
        return volc.decomposeLayers(new VolcengineImageProvider.LayerDecomposeRequest(
            imageDataUri, prompt, maxImages, textRecognition));
    }

    private PipelineResult executeTransparentBoard(PipelineRequest req, ProgressListener listener) {
        listener.onStage("TRANSPARENT_CUTOUT", null, null);
        ImageGenerationProvider provider = resolveProvider(VolcengineImageProvider.PROVIDER_CODE);
        String modelCode = resolveSeedream55Model();
        List<String> refs = StringUtils.hasText(req.userRefDataUri()) ? List.of(req.userRefDataUri()) : List.of();
        CreationPromptCompiler.CompileContext ctx = new CreationPromptCompiler.CompileContext(
            modelCode, "TRANSPARENT_BOARD", req.userPrompt(), !refs.isEmpty(), req.refStrategy(),
            req.nailShape(), req.finish(), req.designStyle(), "TWO_ACCENTS", null,
            req.colorPalette(), null, req.refineNote(), req.refScene());
        String compiledPrompt = promptCompiler.compileTransparentBoard(ctx);
        CandidateArtifact primary = invokeOnce(provider, req.tenantId(), compiledPrompt, modelCode,
            "1:1", refs, 0, "TRANSPARENT_BOARD", req.userPrompt(), "transparent", "png");
        return new PipelineResult(
            primary.image(), primary.image(), List.of(primary), compiledPrompt, compiledPrompt,
            provider.providerCode(), primary.modelUsed(), "SEEDREAM_55_TRANSPARENT", primary.verdict());
    }

    private PipelineResult executeXiaohongshuPoster(PipelineRequest req, ProgressListener listener) {
        listener.onStage("POSTER_RENDER", null, null);
        ImageGenerationProvider provider = resolveProvider(VolcengineImageProvider.PROVIDER_CODE);
        String modelCode = resolveSeedream55Model();
        List<String> refs = StringUtils.hasText(req.userRefDataUri()) ? List.of(req.userRefDataUri()) : List.of();
        CreationPromptCompiler.CompileContext ctx = new CreationPromptCompiler.CompileContext(
            modelCode, "XHS_POSTER", req.userPrompt(), !refs.isEmpty(), "KEEP_LAYOUT",
            req.nailShape(), req.finish(), req.designStyle(), "TWO_ACCENTS", null,
            req.colorPalette(), req.skinTone(), req.refineNote(), req.refScene());
        String compiledPrompt = promptCompiler.compileXiaohongshuPoster(
            ctx, req.posterTitle(), req.posterSubtitle(), req.shapeLabel());
        String ratio = StringUtils.hasText(req.aspectRatio()) ? req.aspectRatio() : "3:4";
        CandidateArtifact primary = invokeOnce(provider, req.tenantId(), compiledPrompt, modelCode,
            ratio, refs, 0, "XHS_POSTER", req.userPrompt(), null, null);
        return new PipelineResult(
            primary.image(), null, List.of(primary), compiledPrompt, null,
            provider.providerCode(), primary.modelUsed(), "SEEDREAM_55_POSTER", primary.verdict());
    }

    private PipelineResult executeSinglePass(PipelineRequest req, ImageGenerationProvider provider,
                                             String modelCode, ProgressListener listener) {
        listener.onStage("GENERATING", null, null);
        List<String> refs = buildSinglePassReferences(req);
        boolean hasRef = !refs.isEmpty();
        boolean wantsTransparent = req.transparentBackground();
        String effectiveModel = wantsTransparent ? resolveSeedream55Model() : modelCode;
        String compiledPrompt = promptCompiler.compile(new CreationPromptCompiler.CompileContext(
            effectiveModel, req.creativeMode(), req.userPrompt(), hasRef, req.refStrategy(),
            req.nailShape(), req.finish(), req.designStyle(), "TWO_ACCENTS", null,
            req.colorPalette(), req.skinTone(), req.refineNote(), req.refScene()));

        CandidateArtifact primary = invokeOnce(provider, req.tenantId(), compiledPrompt, effectiveModel,
            req.aspectRatio(), refs, 0, req.creativeMode(), req.userPrompt(),
            wantsTransparent ? "transparent" : null, wantsTransparent ? "png" : null);
        return new PipelineResult(
            primary.image(), null, List.of(primary), compiledPrompt, null,
            provider.providerCode(), primary.modelUsed(), PipelineMode.FAST.name(), primary.verdict());
    }

    private PipelineResult executeTwoStage(PipelineRequest req, ImageGenerationProvider provider,
                                           String stage1Model, String stage2Model, ProgressListener listener) {
        listener.onStage("STAGE1_BOARD", null, null);
        boolean isRefine = StringUtils.hasText(req.baseBoardDataUri()) && StringUtils.hasText(req.refineNote());
        // 多轮一句话微调优先走 Seedream 5.5 精准编辑模型，保证主体稳定不漂移
        String effectiveStage1Model = isRefine ? stage2Model : stage1Model;

        List<String> stage1Refs;
        String boardPrompt;
        if (isRefine) {
            stage1Refs = List.of(req.baseBoardDataUri());
            CreationPromptCompiler.CompileContext refineCtx = new CreationPromptCompiler.CompileContext(
                effectiveStage1Model, "DESIGN_BOARD", req.userPrompt(), true, "KEEP_LAYOUT",
                req.nailShape(), req.finish(), req.designStyle(), "TWO_ACCENTS", null,
                req.colorPalette(), null, req.refineNote(), "STYLE_REMIX");
            boardPrompt = promptCompiler.compileRefineBoard(refineCtx, req.refineNote());
        } else {
            stage1Refs = StringUtils.hasText(req.userRefDataUri()) ? List.of(req.userRefDataUri()) : List.of();
            CreationPromptCompiler.CompileContext boardCtx = new CreationPromptCompiler.CompileContext(
                effectiveStage1Model, "DESIGN_BOARD", req.userPrompt(), !stage1Refs.isEmpty(), req.refStrategy(),
                req.nailShape(), req.finish(), req.designStyle(), "TWO_ACCENTS", null,
                req.colorPalette(), null, req.refineNote(), req.refScene());
            boardPrompt = promptCompiler.compile(boardCtx);
        }

        CandidateArtifact boardArtifact = invokeOnce(provider, req.tenantId(), boardPrompt, effectiveStage1Model,
            "1:1", stage1Refs, 0, "DESIGN_BOARD", req.userPrompt(), null, null);

        // Stage 1 完成即刻回调，前端第 ~12-15s 先展示 10 指高精设计板
        listener.onStage("BOARD_READY", boardArtifact.image(), boardPrompt);

        // Stage 2: 优先使用用户自己的真手照，其次按「甲型×氛围」匹配纯裸素甲实拍母版
        String boardDataUri = toDataUri(boardArtifact.image());
        List<String> stage2Refs = new ArrayList<>(2);
        stage2Refs.add(boardDataUri);

        boolean isUserRealHand = StringUtils.hasText(req.userHandDataUri());
        boolean hasHandAnchor;
        if (isUserRealHand) {
            stage2Refs.add(req.userHandDataUri());
            hasHandAnchor = true;
        } else {
            Optional<String> styleAnchor = styleAnchorLibrary.resolveAnchorDataUri(
                req.nailShape(), req.designStyle(), req.skinTone());
            styleAnchor.ifPresent(stage2Refs::add);
            hasHandAnchor = styleAnchor.isPresent();
        }

        listener.onStage("STAGE2_HAND", boardArtifact.image(), boardPrompt);
        CreationPromptCompiler.CompileContext handCtx = new CreationPromptCompiler.CompileContext(
            stage2Model, "ON_HAND", req.userPrompt(), true, "KEEP_LAYOUT",
            req.nailShape(), req.finish(), req.designStyle(), "TWO_ACCENTS", null,
            req.colorPalette(), req.skinTone(), req.refineNote(), req.refScene());
        String handPrompt = promptCompiler.compileBoardToHand(handCtx, hasHandAnchor, isUserRealHand);
        String handRatio = StringUtils.hasText(req.aspectRatio()) ? req.aspectRatio() : "3:4";
        CandidateArtifact handArtifact = invokeOnce(provider, req.tenantId(), handPrompt, stage2Model,
            handRatio, stage2Refs, 1, "ON_HAND", req.userPrompt(), null, null);

        String combinedModel = boardArtifact.modelUsed().equals(handArtifact.modelUsed())
            ? handArtifact.modelUsed()
            : boardArtifact.modelUsed() + " -> " + handArtifact.modelUsed();

        return new PipelineResult(
            handArtifact.image(), boardArtifact.image(), List.of(handArtifact),
            handPrompt, boardPrompt, provider.providerCode(), combinedModel,
            PipelineMode.STUDIO_2STAGE.name(), handArtifact.verdict());
    }

    private PipelineResult executeBestOfN(PipelineRequest req, ImageGenerationProvider provider,
                                          String modelCode, int count, ProgressListener listener) {
        listener.onStage("GENERATING", null, null);
        List<String> refs = buildSinglePassReferences(req);
        boolean hasRef = !refs.isEmpty();
        String compiledPrompt = promptCompiler.compile(new CreationPromptCompiler.CompileContext(
            modelCode, req.creativeMode(), req.userPrompt(), hasRef, req.refStrategy(),
            req.nailShape(), req.finish(), req.designStyle(), "TWO_ACCENTS", null,
            req.colorPalette(), req.skinTone(), req.refineNote(), req.refScene()));

        List<CompletableFuture<CandidateArtifact>> futures = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            final int index = i;
            futures.add(CompletableFuture.supplyAsync(() ->
                invokeOnce(provider, req.tenantId(), compiledPrompt, modelCode,
                    req.aspectRatio(), refs, index, req.creativeMode(), req.userPrompt()),
                candidatePool));
        }

        List<CandidateArtifact> succeeded = new ArrayList<>();
        RuntimeException lastError = null;
        for (CompletableFuture<CandidateArtifact> f : futures) {
            try {
                succeeded.add(f.join());
            } catch (CompletionException ex) {
                lastError = ex.getCause() instanceof RuntimeException re ? re : new ProviderUnavailableException(ex.getMessage());
                log.warn("Candidate generation failed in BEST_OF_N: {}", lastError.getMessage());
            }
        }
        if (succeeded.isEmpty()) {
            throw lastError != null ? lastError : new ProviderUnavailableException("all candidates failed");
        }

        CandidateArtifact best = pickBest(succeeded);
        if (best.verdict() != null && !best.verdict().pass() && properties.getQualityGate().getMaxAutoRetries() > 0) {
            String hint = best.verdict().retryHint();
            String retryPrompt = StringUtils.hasText(hint)
                ? compiledPrompt + " Quality correction: " + hint + "."
                : compiledPrompt;
            try {
                CandidateArtifact retried = invokeOnce(provider, req.tenantId(), retryPrompt, modelCode,
                    req.aspectRatio(), refs, count, req.creativeMode(), req.userPrompt());
                succeeded.add(retried);
                best = pickBest(succeeded);
            } catch (RuntimeException retryEx) {
                log.warn("VLM-triggered retry failed, keeping best available candidate: {}", retryEx.getMessage());
            }
        }

        return new PipelineResult(
            best.image(), null, succeeded, compiledPrompt, null,
            provider.providerCode(), best.modelUsed(), PipelineMode.BEST_OF_N.name(), best.verdict());
    }

    private CandidateArtifact invokeOnce(ImageGenerationProvider provider, String tenantId, String prompt,
                                         String modelCode, String aspectRatio, List<String> refs,
                                         int outputIndex, String creativeMode, String userPrompt) {
        return invokeOnce(provider, tenantId, prompt, modelCode, aspectRatio, refs, outputIndex,
            creativeMode, userPrompt, null, null);
    }

    private CandidateArtifact invokeOnce(ImageGenerationProvider provider, String tenantId, String prompt,
                                         String modelCode, String aspectRatio, List<String> refs,
                                         int outputIndex, String creativeMode, String userPrompt,
                                         String background, String outputFormat) {
        final String[] actualModel = {modelCode};
        long seed = ThreadLocalRandom.current().nextLong(1, Integer.MAX_VALUE);
        GenerationCommand cmd = new GenerationCommand(
            System.currentTimeMillis() + outputIndex,
            StringUtils.hasText(tenantId) ? tenantId : "000000",
            prompt, modelCode, aspectRatio, "2K", seed, outputIndex,
            (providerCode, model, call) -> {
                actualModel[0] = model;
                return call.get();
            },
            refs, background, outputFormat);
        GeneratedImage image = provider.generate(cmd);
        CreationQualityJudge.QualityVerdict verdict = qualityJudge.evaluate(image, creativeMode, userPrompt).orElse(null);
        return new CandidateArtifact(image, actualModel[0], verdict);
    }

    private List<String> buildSinglePassReferences(PipelineRequest req) {
        List<String> refs = new ArrayList<>(2);
        if (StringUtils.hasText(req.userRefDataUri())) {
            refs.add(req.userRefDataUri());
        } else if ("ON_HAND".equals(req.creativeMode())) {
            styleAnchorLibrary.resolveAnchorDataUri(req.nailShape(), req.designStyle(), req.skinTone())
                .ifPresent(refs::add);
        }
        return refs;
    }

    private CandidateArtifact pickBest(List<CandidateArtifact> candidates) {
        return candidates.stream()
            .max(Comparator
                .comparingInt((CandidateArtifact c) -> c.verdict() == null ? -1 : c.verdict().totalScore())
                .thenComparingInt(c -> c.image().bytes().length))
            .orElse(candidates.get(0));
    }

    private ImageGenerationProvider resolveProvider(String preferredProvider) {
        if (StringUtils.hasText(preferredProvider)) {
            ImageGenerationProvider direct = providerMap.get(preferredProvider.trim());
            if (direct != null) {
                return direct;
            }
        }
        ImageGenerationProvider configured = providerMap.get(properties.getProvider());
        if (configured != null) {
            return configured;
        }
        ImageGenerationProvider volc = providerMap.get(VolcengineImageProvider.PROVIDER_CODE);
        if (volc != null) {
            return volc;
        }
        ImageGenerationProvider gateway = providerMap.get(ChatGatewayImageProvider.PROVIDER_CODE);
        if (gateway != null) {
            return gateway;
        }
        throw new ProviderUnavailableException("no image generation provider is available");
    }

    private String resolveStageModel(String providerCode, String preferredModel, ModelTier tier, boolean isEditOrFusionStage) {
        if (StringUtils.hasText(preferredModel)) {
            return preferredModel.trim();
        }
        if (VolcengineImageProvider.PROVIDER_CODE.equals(providerCode)) {
            CreationProperties.Volcengine volc = properties.getVolcengine();
            String primary55 = StringUtils.hasText(volc.getModel()) ? volc.getModel().trim() : "doubao-seedream-5-5-261028";
            String edit55 = StringUtils.hasText(volc.getEditModel()) ? volc.getEditModel().trim() : primary55;
            String pro50 = StringUtils.hasText(volc.getProModel()) ? volc.getProModel().trim() : "doubao-seedream-5-0-pro-260628";
            return switch (tier) {
                case SEEDREAM_5_0_PRO -> pro50;
                case HYBRID_PRO_55 -> isEditOrFusionStage ? edit55 : pro50;
                case SEEDREAM_5_5 -> isEditOrFusionStage ? edit55 : primary55;
            };
        }
        if (ChatGatewayImageProvider.PROVIDER_CODE.equals(providerCode)) {
            return isEditOrFusionStage
                ? properties.getChatGateway().getEditModel()
                : properties.getChatGateway().getTextToImageModel();
        }
        return properties.getModel();
    }

    private String resolveSeedream55Model() {
        CreationProperties.Volcengine volc = properties.getVolcengine();
        if (StringUtils.hasText(volc.getLayerModel())) {
            return volc.getLayerModel().trim();
        }
        if (VolcengineImageProvider.isSeedream55(volc.getModel())) {
            return volc.getModel().trim();
        }
        return "doubao-seedream-5-5-261028";
    }

    private static String toDataUri(GeneratedImage image) {
        String mime = StringUtils.hasText(image.mimeType()) ? image.mimeType() : "image/jpeg";
        return "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(image.bytes());
    }
}
