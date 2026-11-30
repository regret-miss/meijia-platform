package org.ruoyi.nail.social.controller;

import cn.dev33.satoken.annotation.SaIgnore;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.security.ConsumerWebConfiguration;
import org.ruoyi.nail.creation.config.CreationProperties;
import org.ruoyi.nail.creation.provider.GeneratedImage;
import org.ruoyi.nail.creation.provider.GenerationHttp;
import org.ruoyi.nail.creation.provider.VolcengineImageProvider;
import org.ruoyi.nail.creation.service.CreationPipelineService;
import org.ruoyi.nail.creation.service.CreationPromptCompiler;
import org.ruoyi.nail.creation.service.CreationPromptDirector;
import org.ruoyi.nail.creation.service.NailPromptEnricher;
import org.ruoyi.nail.social.mapper.ConsumerSocialMapper;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

/**
 * 小程序公共 Banner + AI 穿戴甲灵感工坊（Phase 2+ 完整闭环）：
 * - POST /open/nail/ai/enhance-prompt：把口语大白话（如“显白秋冬”）一键扩写成高定美甲中文描述（LLM + 本地兜底）
 * - POST /open/nail/ai/jobs + GET /open/nail/ai/jobs/{jobId}：异步渐进式两阶段出图（第 ~15s 先展示 10 指设计板，随后出 3:4 实拍上手图）
 * - 支持 3 类图生图场景（来图改款 / 穿搭万物配色 / 拍自己真手 AI 试戴）与结果页「一句话继续微调」
 * - 保留 POST /open/nail/ai/generate 同步接口 100% 向后兼容
 */
@Slf4j
@SaIgnore
@RestController
@RequestMapping("/open/nail")
@ConditionalOnProperty(prefix = "nail.consumer", name = "enabled", havingValue = "true")
public class ConsumerAiArtworkController {
    private static final String DEFAULT_TENANT = "000000";
    private static final int MAX_REF_BYTES = 8 * 1024 * 1024;
    private static final Duration JOB_TTL = Duration.ofMinutes(30);
    private static final Map<String, String> TWO_K_SIZES = Map.ofEntries(
        Map.entry("1:1", "2048x2048"),
        Map.entry("3:4", "1728x2304"),
        Map.entry("4:3", "2304x1728"),
        Map.entry("9:16", "1440x2560"),
        Map.entry("16:9", "2560x1440"),
        Map.entry("2:3", "1664x2496"),
        Map.entry("3:2", "2496x1664"),
        Map.entry("21:9", "3024x1296")
    );

    private final ConsumerSocialMapper mapper;
    private final CreationProperties creationProperties;
    private final GenerationHttp generationHttp;
    private final CreationPromptCompiler promptCompiler;
    private final CreationPipelineService pipelineService;
    private final CreationPromptDirector promptDirector;
    private final NailPromptEnricher promptEnricher;
    private final ObjectMapper objectMapper;
    private final Path uploadDir;
    private final int dailyLimit;
    private final int cooldownSeconds;
    private final ConcurrentHashMap<Long, Instant> lastGenAt = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, WorkshopJob> jobs = new ConcurrentHashMap<>();
    private final ExecutorService jobExecutor = Executors.newFixedThreadPool(4, r -> {
        Thread t = new Thread(r, "nail-workshop-job-");
        t.setDaemon(true);
        return t;
    });

    public ConsumerAiArtworkController(
        ConsumerSocialMapper mapper,
        CreationProperties creationProperties,
        GenerationHttp generationHttp,
        CreationPromptCompiler promptCompiler,
        ObjectMapper objectMapper,
        String uploadDirPath,
        int dailyLimit,
        int cooldownSeconds) {
        this(mapper, creationProperties, generationHttp, promptCompiler, null, null, new NailPromptEnricher(),
            objectMapper, uploadDirPath, dailyLimit, cooldownSeconds);
    }

    @Autowired
    public ConsumerAiArtworkController(
        ConsumerSocialMapper mapper,
        CreationProperties creationProperties,
        GenerationHttp generationHttp,
        CreationPromptCompiler promptCompiler,
        ObjectProvider<CreationPipelineService> pipelineServiceProvider,
        ObjectProvider<CreationPromptDirector> promptDirectorProvider,
        ObjectProvider<NailPromptEnricher> promptEnricherProvider,
        ObjectMapper objectMapper,
        @Value("${nail.media.upload-dir:data/uploads/nail-mp}") String uploadDirPath,
        @Value("${nail.ai.daily-limit:10}") int dailyLimit,
        @Value("${nail.ai.cooldown-seconds:15}") int cooldownSeconds) {
        this(mapper, creationProperties, generationHttp, promptCompiler,
            pipelineServiceProvider.getIfAvailable(),
            promptDirectorProvider.getIfAvailable(),
            promptEnricherProvider.getIfAvailable(NailPromptEnricher::new),
            objectMapper, uploadDirPath, dailyLimit, cooldownSeconds);
    }

    ConsumerAiArtworkController(
        ConsumerSocialMapper mapper,
        CreationProperties creationProperties,
        GenerationHttp generationHttp,
        CreationPromptCompiler promptCompiler,
        CreationPipelineService pipelineService,
        CreationPromptDirector promptDirector,
        NailPromptEnricher promptEnricher,
        ObjectMapper objectMapper,
        String uploadDirPath,
        int dailyLimit,
        int cooldownSeconds) {
        this.mapper = mapper;
        this.creationProperties = creationProperties;
        this.generationHttp = generationHttp;
        this.promptCompiler = promptCompiler;
        this.pipelineService = pipelineService;
        this.promptDirector = promptDirector;
        this.promptEnricher = promptEnricher == null ? new NailPromptEnricher() : promptEnricher;
        this.objectMapper = objectMapper;
        this.uploadDir = Paths.get(uploadDirPath).toAbsolutePath().normalize();
        this.dailyLimit = Math.max(1, dailyLimit);
        this.cooldownSeconds = Math.max(0, cooldownSeconds);
    }

    @GetMapping("/banners")
    public R<List<BannerView>> banners(
        @RequestAttribute(value = ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE, required = false) ConsumerPrincipal principal,
        @RequestParam(required = false) String slot) {
        String tenantId = principal != null ? principal.tenantId() : DEFAULT_TENANT;
        return R.ok(mapper.listActiveBanners(tenantId, slot).stream().map(b -> new BannerView(
            String.valueOf(b.getId()), b.getSlot(), b.getTitle(), b.getSubtitle(), b.getCtaText(),
            b.getImageUrl(), b.getLinkUrl(), b.getLinkedProductId() == null ? "" : String.valueOf(b.getLinkedProductId())
        )).toList());
    }

    @GetMapping("/ai/artworks")
    public R<List<ArtworkView>> listMyArtworks(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal) {
        return R.ok(mapper.listMyAiArtworks(principal.tenantId(), principal.consumerId()).stream()
            .map(r -> toView(r, "", List.of(), "FAST", null)).toList());
    }

    @DeleteMapping("/ai/artworks/{id}")
    public R<Void> deleteMyArtwork(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @PathVariable long id) {
        int deleted = mapper.deleteMyAiArtwork(principal.tenantId(), principal.consumerId(), id);
        if (deleted == 0) {
            return R.fail("作品不存在或无权删除");
        }
        return R.ok();
    }

    @GetMapping("/ai/quota")
    public R<Map<String, Integer>> quota(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal) {
        int used = mapper.countTodayAiArtworks(principal.tenantId(), principal.consumerId());
        int remaining = Math.max(0, dailyLimit - used);
        return R.ok(Map.of(
            "dailyLimit", dailyLimit,
            "usedToday", used,
            "remaining", remaining,
            "cooldownSeconds", cooldownSeconds
        ));
    }

    /** 查询当前已接入的生图模型与 Seedream 5.5 特色能力清单 */
    @GetMapping("/ai/models")
    public R<Map<String, Object>> modelCapabilities() {
        CreationProperties.Volcengine volc = creationProperties.getVolcengine();
        List<Map<String, Object>> tiers = List.of(
            Map.of(
                "tier", "SEEDREAM_5_5",
                "label", "Seedream 5.5 旗舰",
                "modelId", StringUtils.hasText(volc.getModel()) ? volc.getModel() : "doubao-seedream-5-5-261028",
                "desc", "极速 10-15s · 精准多轮编辑 / 多图融合 / 原生透明底 / 拆 10 片单甲 / 中文海报",
                "recommended", true
            ),
            Map.of(
                "tier", "SEEDREAM_5_0_PRO",
                "label", "Seedream 5.0 Pro 艺术",
                "modelId", StringUtils.hasText(volc.getProModel()) ? volc.getProModel() : "doubao-seedream-5-0-pro-260628",
                "desc", "厚重沙龙艺术质感 · 创意发散力强（~30s）",
                "recommended", false
            ),
            Map.of(
                "tier", "HYBRID_PRO_55",
                "label", "5.0 Pro + 5.5 联手",
                "modelId", (StringUtils.hasText(volc.getProModel()) ? volc.getProModel() : "doubao-seedream-5-0-pro-260628")
                    + " -> " + (StringUtils.hasText(volc.getEditModel()) ? volc.getEditModel() : "doubao-seedream-5-5-261028"),
                "desc", "Stage 1 走 5.0 Pro 创意绘板 + Stage 2 走 5.5 精准上手融合",
                "recommended", false
            )
        );
        return R.ok(Map.of(
            "defaultTier", "SEEDREAM_5_5",
            "tiers", tiers,
            "features55", List.of("TRANSPARENT_BOARD", "LAYER_DECOMPOSE", "XHS_POSTER", "MULTI_TURN_REFINE")
        ));
    }

    /**
     * Doubao-Seedream-5.5 专属：一键图层拆分（把 10 指设计板拆成 10 片独立透明底单甲 PNG + 中文工艺说明，或把小红书海报拆成可改字图层）。
     */
    @PostMapping("/ai/decompose-layers")
    public R<DecomposeLayersView> decomposeLayers(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @Valid @RequestBody DecomposeLayersRequest body) {
        if (pipelineService == null) {
            return R.fail("Seedream 5.5 图层拆分管线未就绪");
        }
        String imageDataUri = resolveReferenceDataUri(body.imageUrl());
        if (!StringUtils.hasText(imageDataUri)) {
            return R.fail("请提供有效的待拆层图片地址");
        }
        String mode = StringUtils.hasText(body.mode()) ? body.mode().trim().toUpperCase(Locale.ROOT) : "NAIL_SPLIT";
        boolean posterMode = "POSTER_LAYERS".equals(mode) || "POSTER".equals(mode);
        int maxImages = body.maxImages() != null && body.maxImages() > 0
            ? body.maxImages()
            : (posterMode ? 20 : 12);
        boolean textRec = body.textRecognition() != null ? body.textRecognition() : posterMode;
        String prompt = StringUtils.hasText(body.prompt()) ? body.prompt().trim()
            : (posterMode ? "拆分背景、美甲主体与所有独立文字排版图层" : "");

        try {
            ensureVolcengineApiKeySynced();
            VolcengineImageProvider.LayerDecomposeResult result = pipelineService.decomposeLayers(
                imageDataUri, prompt, maxImages, textRec);
            List<LayerItemView> items = new ArrayList<>(result.layers().size());
            for (VolcengineImageProvider.DecomposedLayer layer : result.layers()) {
                String url = persistRawBytesWithPrefix("layer-", layer.bytes());
                items.add(new LayerItemView(
                    layer.zIndex(), layer.name(), layer.description(), layer.background(),
                    layer.width(), layer.height(), url,
                    layer.bboxAbsolute(), layer.bboxNormalized(), layer.recognizedText()
                ));
            }
            return R.ok(new DecomposeLayersView(result.modelUsed(), mode, items.size(), items));
        } catch (Exception ex) {
            log.warn("Seedream 5.5 layer decomposition failed: {}", ex.getMessage());
            return R.fail("图层拆分失败：" + (ex.getMessage() == null ? "服务繁忙，请稍后重试" : ex.getMessage()));
        }
    }

    /** AI 一键润色/帮写美甲需求（优先走 LLM，超时或未配置立即用本地高定配方兜底） */
    @PostMapping("/ai/enhance-prompt")
    public R<EnhancePromptView> enhancePrompt(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @Valid @RequestBody EnhancePromptRequest body) {
        String raw = body.prompt() == null ? "" : body.prompt().trim();
        String shape = StringUtils.hasText(body.shape()) ? body.shape().trim() : "杏仁甲 · 16mm";
        String finish = normalizeFinishCode(body.finish());
        String style = normalizeStyleCode(body.designStyle());
        String refScene = normalizeRefScene(body.refScene());
        if (promptDirector != null) {
            Optional<String> llmResult = promptDirector.enhanceChineseBrief(
                raw, shape, body.finish(), body.designStyle(), refScene, body.skinTone());
            if (llmResult.isPresent()) {
                return R.ok(new EnhancePromptView(llmResult.get(), true));
            }
        }
        String fallback = promptEnricher.enrichChineseForUi(raw, shape, finish, style, refScene);
        return R.ok(new EnhancePromptView(fallback, false));
    }

    /** 异步渐进式 AI 生图入口（推荐小程序主用）：秒返 jobId，轮询时第 ~15s 先展示 10 指设计板 */
    @PostMapping("/ai/jobs")
    public R<JobView> createJob(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @Valid @RequestBody GenerateRequest body) {
        String validationError = validateQuotaAndInput(principal, body);
        if (validationError != null) {
            return R.fail(validationError);
        }
        if (pipelineService == null) {
            return R.fail("AI 异步生图管线未就绪");
        }
        cleanupExpiredJobs();
        String jobId = "job-" + UUID.randomUUID().toString().replace("-", "");
        WorkshopJob job = new WorkshopJob(jobId, principal.tenantId(), principal.consumerId());
        jobs.put(jobId, job);

        String userPrompt = resolveEffectivePrompt(body);
        String rawShape = StringUtils.hasText(body.shape()) ? body.shape().trim() : "杏仁甲 · 16mm";
        String creativeMode = normalizeCreativeMode(body.creativeMode());
        String aspectRatio = normalizeAspectRatio(body.aspectRatio(), creativeMode);
        String refDataUri = resolveReferenceDataUri(body.refImageUrl());
        String userHandDataUri = resolveReferenceDataUri(body.handImageUrl());
        String baseBoardDataUri = resolveReferenceDataUri(body.baseBoardImageUrl());
        String refScene = normalizeRefScene(body.refScene());
        CreationPipelineService.PipelineMode pipelineMode = CreationPipelineService.PipelineMode.resolve(body.pipelineMode());

        jobExecutor.submit(() -> runAsyncJob(
            job, principal, body, userPrompt, rawShape, creativeMode, aspectRatio,
            refDataUri, userHandDataUri, baseBoardDataUri, refScene, pipelineMode));

        return R.ok(job.toView());
    }

    /** 查询异步渐进式 AI 生图进度与阶段成图 */
    @GetMapping("/ai/jobs/{jobId}")
    public R<JobView> getJob(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @PathVariable String jobId) {
        WorkshopJob job = jobs.get(jobId);
        if (job == null
            || !principal.tenantId().equals(job.tenantId)
            || !principal.consumerId().equals(job.consumerId)) {
            return R.fail("生成任务不存在或已过期");
        }
        return R.ok(job.toView());
    }

    /** 同步生图入口（保留 100% 兼容） */
    @PostMapping("/ai/generate")
    public R<ArtworkView> generate(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @Valid @RequestBody GenerateRequest body) {
        String validationError = validateQuotaAndInput(principal, body);
        if (validationError != null) {
            return R.fail(validationError);
        }

        String userPrompt = resolveEffectivePrompt(body);
        String rawShape = StringUtils.hasText(body.shape()) ? body.shape().trim() : "杏仁甲 · 16mm";
        String creativeMode = normalizeCreativeMode(body.creativeMode());
        String aspectRatio = normalizeAspectRatio(body.aspectRatio(), creativeMode);
        String refDataUri = resolveReferenceDataUri(body.refImageUrl());
        String userHandDataUri = resolveReferenceDataUri(body.handImageUrl());
        String baseBoardDataUri = resolveReferenceDataUri(body.baseBoardImageUrl());
        String refScene = normalizeRefScene(body.refScene());
        CreationPipelineService.PipelineMode pipelineMode = CreationPipelineService.PipelineMode.resolve(body.pipelineMode());

        boolean usePipeline = pipelineService != null
            && (pipelineMode != CreationPipelineService.PipelineMode.FAST
                || StringUtils.hasText(body.preferredProvider())
                || StringUtils.hasText(body.modelTier())
                || Boolean.TRUE.equals(body.transparentBackground())
                || "TRANSPARENT_BOARD".equals(creativeMode)
                || "XHS_POSTER".equals(creativeMode)
                || StringUtils.hasText(userHandDataUri)
                || StringUtils.hasText(baseBoardDataUri)
                || "OOTD_MATCH".equals(refScene));
        if (usePipeline) {
            return executeViaPipeline(principal, body, userPrompt, rawShape, creativeMode, aspectRatio,
                refDataUri, userHandDataUri, baseBoardDataUri, refScene, pipelineMode);
        }
        return executeDirectVolcengine(principal, body, userPrompt, rawShape, creativeMode, aspectRatio, refDataUri, refScene);
    }

    private String validateQuotaAndInput(ConsumerPrincipal principal, GenerateRequest body) {
        boolean hasPrompt = StringUtils.hasText(body.prompt());
        boolean hasRef = StringUtils.hasText(body.refImageUrl());
        boolean hasRefine = StringUtils.hasText(body.baseBoardImageUrl()) && StringUtils.hasText(body.refineNote());
        if (!hasPrompt && !hasRef && !hasRefine) {
            return "请输入美甲灵感描述，或上传一张参考图";
        }
        int usedToday = mapper.countTodayAiArtworks(principal.tenantId(), principal.consumerId());
        if (usedToday >= dailyLimit) {
            return "今日 AI 生图免费额度已用完（" + dailyLimit + " 次/日），请明日再试";
        }
        if (cooldownSeconds > 0) {
            Instant now = Instant.now();
            Instant prev = lastGenAt.get(principal.consumerId());
            if (prev != null) {
                long elapsed = Duration.between(prev, now).getSeconds();
                if (elapsed < cooldownSeconds) {
                    return "操作过于频繁，请 " + (cooldownSeconds - elapsed) + " 秒后再生成";
                }
            }
            lastGenAt.put(principal.consumerId(), now);
        }
        return null;
    }

    private String resolveEffectivePrompt(GenerateRequest body) {
        if (StringUtils.hasText(body.prompt())) {
            return body.prompt().trim();
        }
        if (StringUtils.hasText(body.refineNote())) {
            return body.refineNote().trim();
        }
        String scene = normalizeRefScene(body.refScene());
        if ("OOTD_MATCH".equals(scene)) {
            return "根据参考穿搭提取主色盘与织物质感定制配套显白穿戴甲";
        }
        return "参考上传的美甲灵感图升级为高定清透沙龙质感穿戴甲";
    }

    private void runAsyncJob(WorkshopJob job, ConsumerPrincipal principal, GenerateRequest body, String userPrompt,
                             String rawShape, String creativeMode, String aspectRatio,
                             String refDataUri, String userHandDataUri, String baseBoardDataUri,
                             String refScene, CreationPipelineService.PipelineMode pipelineMode) {
        try {
            ensureVolcengineApiKeySynced();
            var req = buildPipelineRequest(principal, body, userPrompt, rawShape, creativeMode, aspectRatio,
                refDataUri, userHandDataUri, baseBoardDataUri, refScene, pipelineMode);
            CreationPipelineService.PipelineResult result = pipelineService.execute(req, (stage, boardImg, boardPrompt) -> {
                if ("BOARD_READY".equals(stage) && boardImg != null) {
                    try {
                        String boardUrl = persistBytes(boardImg);
                        job.markBoardReady(boardUrl);
                    } catch (IOException ioEx) {
                        log.warn("Failed to persist stage-1 board image for job {}", job.jobId, ioEx);
                    }
                } else {
                    job.updateStage(stage);
                }
            });

            String primaryUrl = persistBytes(result.primaryImage());
            String boardUrl = StringUtils.hasText(job.boardImageUrl)
                ? job.boardImageUrl
                : (result.boardImage() != null ? persistBytes(result.boardImage()) : "");
            List<String> candidateUrls = new ArrayList<>();
            candidateUrls.add(primaryUrl);
            for (CreationPipelineService.CandidateArtifact c : result.candidates()) {
                if (c.image() != result.primaryImage()) {
                    candidateUrls.add(persistBytes(c.image()));
                }
            }
            var row = buildArtworkRow(principal, userPrompt, result.primaryPrompt(), body.refImageUrl(),
                result.modelUsed(), rawShape);
            row.setResultImageUrl(primaryUrl);
            row.setStatus("DONE");
            row.setErrorMsg("");
            mapper.insertAiArtwork(row);
            Integer qualityScore = result.qualityVerdict() == null ? null : result.qualityVerdict().totalScore();
            ArtworkView view = toView(row, boardUrl, candidateUrls, result.pipelineMode(), qualityScore);
            job.markDone(view, primaryUrl, boardUrl, candidateUrls);
        } catch (Exception ex) {
            lastGenAt.remove(principal.consumerId());
            String msg = ex.getMessage() == null ? "AI 生图失败" : ex.getMessage();
            try {
                var row = buildArtworkRow(principal, userPrompt, "", body.refImageUrl(),
                    StringUtils.hasText(body.preferredProvider()) ? body.preferredProvider() : creationProperties.getModel(), rawShape);
                row.setStatus("FAILED");
                row.setResultImageUrl("");
                row.setErrorMsg(msg.substring(0, Math.min(480, msg.length())));
                mapper.insertAiArtwork(row);
            } catch (Exception ignored) { }
            job.markFailed(msg);
        }
    }

    private R<ArtworkView> executeViaPipeline(ConsumerPrincipal principal, GenerateRequest body, String userPrompt,
                                              String rawShape, String creativeMode, String aspectRatio,
                                              String refDataUri, String userHandDataUri, String baseBoardDataUri,
                                              String refScene, CreationPipelineService.PipelineMode pipelineMode) {
        ensureVolcengineApiKeySynced();
        var req = buildPipelineRequest(principal, body, userPrompt, rawShape, creativeMode, aspectRatio,
            refDataUri, userHandDataUri, baseBoardDataUri, refScene, pipelineMode);
        try {
            CreationPipelineService.PipelineResult result = pipelineService.execute(req);
            String primaryUrl = persistBytes(result.primaryImage());
            String boardUrl = result.boardImage() != null ? persistBytes(result.boardImage()) : "";
            List<String> candidateUrls = new ArrayList<>();
            candidateUrls.add(primaryUrl);
            for (CreationPipelineService.CandidateArtifact c : result.candidates()) {
                if (c.image() != result.primaryImage()) {
                    candidateUrls.add(persistBytes(c.image()));
                }
            }
            var row = buildArtworkRow(principal, userPrompt, result.primaryPrompt(), body.refImageUrl(),
                result.modelUsed(), rawShape);
            row.setResultImageUrl(primaryUrl);
            row.setStatus("DONE");
            row.setErrorMsg("");
            mapper.insertAiArtwork(row);
            Integer qualityScore = result.qualityVerdict() == null ? null : result.qualityVerdict().totalScore();
            return R.ok(toView(row, boardUrl, candidateUrls, result.pipelineMode(), qualityScore));
        } catch (Exception ex) {
            lastGenAt.remove(principal.consumerId());
            var row = buildArtworkRow(principal, userPrompt, "", body.refImageUrl(),
                StringUtils.hasText(body.preferredProvider()) ? body.preferredProvider() : creationProperties.getModel(), rawShape);
            row.setStatus("FAILED");
            row.setResultImageUrl("");
            String msg = ex.getMessage() == null ? "生图失败" : ex.getMessage();
            row.setErrorMsg(msg.substring(0, Math.min(480, msg.length())));
            mapper.insertAiArtwork(row);
            return R.fail("AI 生图失败：" + msg);
        }
    }

    private CreationPipelineService.PipelineRequest buildPipelineRequest(
        ConsumerPrincipal principal, GenerateRequest body, String userPrompt, String rawShape,
        String creativeMode, String aspectRatio, String refDataUri, String userHandDataUri,
        String baseBoardDataUri, String refScene, CreationPipelineService.PipelineMode pipelineMode) {
        return new CreationPipelineService.PipelineRequest(
            principal.tenantId(),
            userPrompt,
            creativeMode,
            aspectRatio,
            normalizeShapeCode(rawShape),
            normalizeFinishCode(body.finish()),
            normalizeStyleCode(body.designStyle()),
            null,
            body.skinTone(),
            normalizeRefStrategy(body.refStrategy()),
            refDataUri,
            pipelineMode,
            body.preferredProvider(),
            null,
            body.candidateCount() == null ? 0 : body.candidateCount(),
            refScene,
            userHandDataUri,
            baseBoardDataUri,
            body.refineNote(),
            body.modelTier(),
            Boolean.TRUE.equals(body.transparentBackground()),
            body.posterTitle(),
            body.posterSubtitle(),
            rawShape
        );
    }

    private R<ArtworkView> executeDirectVolcengine(ConsumerPrincipal principal, GenerateRequest body, String userPrompt,
                                                   String rawShape, String creativeMode, String aspectRatio,
                                                   String refDataUri, String refScene) {
        CreationProperties.Volcengine volc = creationProperties.getVolcengine();
        String apiKey = volc.getApiKey();
        if (!StringUtils.hasText(apiKey)) {
            apiKey = System.getenv("VOLC_ARK_API_KEY");
        }
        if (!StringUtils.hasText(apiKey)) {
            return R.fail("火山方舟 API Key 未配置（请设置环境变量 VOLC_ARK_API_KEY）");
        }

        List<String> candidates = new ArrayList<>();
        if (StringUtils.hasText(volc.getModel())) candidates.add(volc.getModel().trim());
        if (volc.getFallbackModels() != null) {
            for (String m : volc.getFallbackModels()) {
                if (StringUtils.hasText(m) && !candidates.contains(m.trim())) candidates.add(m.trim());
            }
        }
        if (candidates.isEmpty()) {
            candidates.add("doubao-seedream-5-5-261028");
        }

        String size = TWO_K_SIZES.getOrDefault(aspectRatio, "1728x2304");
        boolean hasRef = StringUtils.hasText(refDataUri);
        String primaryModel = candidates.get(0);

        String compiledPrompt = promptCompiler.compile(new CreationPromptCompiler.CompileContext(
            primaryModel,
            creativeMode,
            userPrompt,
            hasRef,
            normalizeRefStrategy(body.refStrategy()),
            normalizeShapeCode(rawShape),
            normalizeFinishCode(body.finish()),
            normalizeStyleCode(body.designStyle()),
            "TWO_ACCENTS",
            null,
            null,
            body.skinTone(),
            body.refineNote(),
            refScene
        ));

        byte[] imageBytes = null;
        String usedModel = primaryModel;
        String lastError = "";

        for (String model : candidates) {
            try {
                imageBytes = callSeedream(volc.getBaseUrl(), apiKey, model, compiledPrompt, size, refDataUri);
                usedModel = model;
                break;
            } catch (Exception ex) {
                lastError = ex.getMessage();
                log.warn("Seedream model {} failed, trying next candidate: {}", model, lastError);
            }
        }

        var row = buildArtworkRow(principal, userPrompt, compiledPrompt, body.refImageUrl(), usedModel, rawShape);
        if (imageBytes == null || imageBytes.length == 0) {
            lastGenAt.remove(principal.consumerId());
            row.setStatus("FAILED");
            row.setResultImageUrl("");
            row.setErrorMsg(lastError == null ? "生图失败" : lastError.substring(0, Math.min(480, lastError.length())));
            mapper.insertAiArtwork(row);
            return R.fail("AI 生图失败：" + lastError);
        }

        try {
            String url = persistRawBytes(imageBytes);
            row.setResultImageUrl(url);
            row.setStatus("DONE");
            row.setErrorMsg("");
            mapper.insertAiArtwork(row);
            return R.ok(toView(row, "", List.of(url), "FAST", null));
        } catch (Exception ioEx) {
            log.error("Failed to persist generated AI artwork", ioEx);
            return R.fail("图片落盘失败：" + ioEx.getMessage());
        }
    }

    private void ensureVolcengineApiKeySynced() {
        CreationProperties.Volcengine volc = creationProperties.getVolcengine();
        if (!StringUtils.hasText(volc.getApiKey())) {
            String envKey = System.getenv("VOLC_ARK_API_KEY");
            if (StringUtils.hasText(envKey)) {
                volc.setApiKey(envKey.trim());
            }
        }
    }

    private void cleanupExpiredJobs() {
        Instant cutoff = Instant.now().minus(JOB_TTL);
        jobs.entrySet().removeIf(e -> e.getValue().createdAt.isBefore(cutoff));
    }

    private ConsumerSocialMapper.AiArtworkRow buildArtworkRow(ConsumerPrincipal principal, String userPrompt,
                                                              String compiledPrompt, String refImageUrl,
                                                              String usedModel, String rawShape) {
        String consumerName = mapper.findDisplayName(principal.consumerId());
        var row = new ConsumerSocialMapper.AiArtworkRow();
        row.setTenantId(principal.tenantId());
        row.setConsumerId(principal.consumerId());
        row.setConsumerName(StringUtils.hasText(consumerName) ? consumerName : "LUMI体验官");
        row.setPrompt(userPrompt);
        row.setCompiledPrompt(compiledPrompt);
        row.setRefImageUrl(refImageUrl == null ? "" : refImageUrl.trim());
        row.setModelUsed(usedModel);
        row.setShape(rawShape);
        return row;
    }

    private String persistBytes(GeneratedImage img) throws IOException {
        return persistRawBytes(img.bytes());
    }

    private String persistRawBytes(byte[] imageBytes) throws IOException {
        return persistRawBytesWithPrefix("ai-", imageBytes);
    }

    private String persistRawBytesWithPrefix(String prefix, byte[] imageBytes) throws IOException {
        Files.createDirectories(uploadDir);
        boolean isPng = imageBytes.length > 4 && (imageBytes[0] & 0xFF) == 0x89 && imageBytes[1] == 0x50;
        String ext = isPng ? "png" : "jpg";
        String filename = prefix + UUID.randomUUID().toString().replace("-", "") + "." + ext;
        Files.write(uploadDir.resolve(filename), imageBytes);
        return "/open/nail/media/" + filename;
    }

    private byte[] callSeedream(String baseUrl, String apiKey, String model, String prompt, String size,
                                String refDataUri) throws Exception {
        ObjectNode req = objectMapper.createObjectNode();
        req.put("model", model);
        req.put("prompt", prompt);
        req.put("size", size);
        req.put("response_format", "b64_json");
        if (!VolcengineImageProvider.isSeedream55(model)) {
            req.put("seed", ThreadLocalRandom.current().nextInt(1, Integer.MAX_VALUE));
        }
        req.put("watermark", false);
        if (StringUtils.hasText(refDataUri)) {
            ArrayNode imgs = objectMapper.createArrayNode();
            imgs.add(refDataUri);
            req.set("image", imgs);
        }
        String respBody = generationHttp.postJson(
            baseUrl + "/images/generations",
            Map.of("Authorization", "Bearer " + apiKey),
            req.toString()
        );
        JsonNode root = objectMapper.readTree(respBody);
        if (root.has("error") && root.path("error").isObject()) {
            throw new IllegalStateException(root.path("error").path("code").asText("") + " " + root.path("error").path("message").asText(""));
        }
        JsonNode data = root.path("data");
        if (!data.isArray() || data.isEmpty()) {
            throw new IllegalStateException("火山方舟未返回图片结果");
        }
        JsonNode item = data.get(0);
        String b64 = item.path("b64_json").asText("");
        if (StringUtils.hasText(b64)) {
            return Base64.getDecoder().decode(b64);
        }
        String url = item.path("url").asText("");
        if (StringUtils.hasText(url)) {
            return generationHttp.download(url);
        }
        throw new IllegalStateException("返回结果中无图片数据");
    }

    String resolveReferenceDataUri(String refImageUrl) {
        if (!StringUtils.hasText(refImageUrl)) return null;
        String trimmed = refImageUrl.trim();
        try {
            if (trimmed.startsWith("data:image/") && trimmed.contains(";base64,") && trimmed.length() <= MAX_REF_BYTES * 2) {
                return trimmed;
            }
            int idx = trimmed.indexOf("/open/nail/media/");
            if (idx >= 0) {
                String filename = trimmed.substring(idx + "/open/nail/media/".length());
                int qIdx = filename.indexOf('?');
                if (qIdx >= 0) filename = filename.substring(0, qIdx);
                if (filename.matches("[a-zA-Z0-9._-]+")) {
                    Path p = uploadDir.resolve(filename).normalize();
                    if (p.startsWith(uploadDir) && Files.exists(p)) {
                        byte[] bytes = Files.readAllBytes(p);
                        return toDataUri(bytes, filename);
                    }
                }
            }
            if (trimmed.startsWith("https://")) {
                URI uri = URI.create(trimmed);
                if (isSafePublicHost(uri.getHost())) {
                    byte[] bytes = generationHttp.download(trimmed);
                    if (bytes != null && bytes.length > 0 && bytes.length <= MAX_REF_BYTES) {
                        return toDataUri(bytes, uri.getPath());
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Ignore unreadable reference image {}: {}", trimmed, e.getMessage());
        }
        return null;
    }

    private static String toDataUri(byte[] bytes, String hintPath) {
        if (bytes == null || bytes.length == 0 || bytes.length > MAX_REF_BYTES) {
            return null;
        }
        String mime = detectImageMime(bytes, hintPath);
        if (mime == null) {
            return null;
        }
        return "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(bytes);
    }

    private static String detectImageMime(byte[] bytes, String hintPath) {
        if (bytes.length >= 8
            && (bytes[0] & 0xFF) == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4E && bytes[3] == 0x47) {
            return "image/png";
        }
        if (bytes.length >= 3 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8) {
            return "image/jpeg";
        }
        if (bytes.length >= 12
            && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
            && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') {
            return "image/webp";
        }
        if (hintPath != null) {
            String lower = hintPath.toLowerCase(Locale.ROOT);
            if (lower.endsWith(".png")) return "image/png";
            if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
            if (lower.endsWith(".webp")) return "image/webp";
        }
        return null;
    }

    private static boolean isSafePublicHost(String host) {
        if (!StringUtils.hasText(host)) return false;
        try {
            for (InetAddress address : InetAddress.getAllByName(host)) {
                if (address.isAnyLocalAddress()
                    || address.isLoopbackAddress()
                    || address.isLinkLocalAddress()
                    || address.isSiteLocalAddress()
                    || address.isMulticastAddress()) {
                    return false;
                }
            }
            return true;
        } catch (Exception ex) {
            return false;
        }
    }

    static String normalizeCreativeMode(String mode) {
        if (!StringUtils.hasText(mode)) return "ON_HAND";
        String upper = mode.trim().toUpperCase(Locale.ROOT);
        if (Set.of("DESIGN_BOARD", "SINGLE_NAIL", "ON_HAND", "TRANSPARENT_BOARD", "XHS_POSTER").contains(upper)) {
            return upper;
        }
        if (mode.contains("透明") || mode.contains("免抠")) return "TRANSPARENT_BOARD";
        if (mode.contains("海报") || mode.contains("晒单")) return "XHS_POSTER";
        if (mode.contains("排版") || mode.contains("设计板")) return "DESIGN_BOARD";
        if (mode.contains("单枚") || mode.contains("单甲")) return "SINGLE_NAIL";
        return "ON_HAND";
    }

    static String normalizeAspectRatio(String ratio, String creativeMode) {
        if (StringUtils.hasText(ratio) && TWO_K_SIZES.containsKey(ratio.trim())) {
            return ratio.trim();
        }
        return ("ON_HAND".equals(creativeMode) || "XHS_POSTER".equals(creativeMode)) ? "3:4" : "1:1";
    }

    static String normalizeRefScene(String scene) {
        if (!StringUtils.hasText(scene)) return "STYLE_REMIX";
        String upper = scene.trim().toUpperCase(Locale.ROOT);
        if (Set.of("STYLE_REMIX", "OOTD_MATCH", "TRY_ON_HAND").contains(upper)) {
            return upper;
        }
        return "STYLE_REMIX";
    }

    static String normalizeRefStrategy(String strategy) {
        if (!StringUtils.hasText(strategy)) return "KEEP_PALETTE";
        String upper = strategy.trim().toUpperCase(Locale.ROOT);
        if (Set.of("KEEP_PALETTE", "KEEP_LAYOUT", "KEEP_TEXTURE", "REINTERPRET").contains(upper)) {
            return upper;
        }
        return "KEEP_PALETTE";
    }

    static String normalizeShapeCode(String raw) {
        if (!StringUtils.hasText(raw)) return "ALMOND";
        String upper = raw.trim().toUpperCase(Locale.ROOT);
        if (Set.of("SHORT_ALMOND", "SHORT_SQUOVAL", "ALMOND", "SQUARE", "COFFIN", "ROUND", "STILETTO", "LIPSTICK").contains(upper)) {
            return upper;
        }
        if (raw.contains("短方圆") || raw.contains("方圆")) return "SHORT_SQUOVAL";
        if (raw.contains("短杏仁")) return "SHORT_ALMOND";
        if (raw.contains("杏仁")) return "ALMOND";
        if (raw.contains("芭蕾") || raw.contains("梯形")) return "COFFIN";
        if (raw.contains("椭圆") || raw.contains("圆")) return "ROUND";
        if (raw.contains("方")) return "SQUARE";
        if (raw.contains("尖")) return "STILETTO";
        if (raw.contains("口红")) return "LIPSTICK";
        return "ALMOND";
    }

    static String normalizeFinishCode(String raw) {
        if (!StringUtils.hasText(raw)) return null;
        String upper = raw.trim().toUpperCase(Locale.ROOT);
        if (Set.of("VELVET_CAT_EYE", "JELLY", "CHROME", "MICRO_FRENCH", "AURA", "SCULPTED_GEL",
            "GLOSSY_GEL", "FRENCH_TIP", "MILK_BATH", "OMBRE", "GLITTER", "PEARL").contains(upper)) {
            return upper;
        }
        if (raw.contains("猫眼") || raw.contains("玻璃珠")) return "VELVET_CAT_EYE";
        if (raw.contains("果冻") || raw.contains("冰透") || raw.contains("透色")) return "JELLY";
        if (raw.contains("镜面") || raw.contains("金属") || raw.contains("银")) return "CHROME";
        if (raw.contains("微法式")) return "MICRO_FRENCH";
        if (raw.contains("法式")) return "FRENCH_TIP";
        if (raw.contains("腮红") || raw.contains("光晕")) return "AURA";
        if (raw.contains("雕花") || raw.contains("立体") || raw.contains("浮雕")) return "SCULPTED_GEL";
        if (raw.contains("奶浴") || raw.contains("乳白")) return "MILK_BATH";
        if (raw.contains("渐变")) return "OMBRE";
        if (raw.contains("细闪") || raw.contains("亮片") || raw.contains("闪粉")) return "GLITTER";
        if (raw.contains("珍珠") || raw.contains("贝壳")) return "PEARL";
        if (raw.contains("光疗") || raw.contains("封层")) return "GLOSSY_GEL";
        return null;
    }

    static String normalizeStyleCode(String raw) {
        if (!StringUtils.hasText(raw)) return null;
        String upper = raw.trim().toUpperCase(Locale.ROOT);
        if (Set.of("QUIET_LUXURY", "KOREAN_CLEAR", "RUNWAY", "FUTURISTIC", "ROMANTIC", "SWEET_COOL",
            "MINIMALIST", "Y2K", "COQUETTE", "OLD_MONEY", "DOPAMINE", "MORANDI").contains(upper)) {
            return upper;
        }
        if (raw.contains("韩系") || raw.contains("清透")) return "KOREAN_CLEAR";
        if (raw.contains("甜酷") || raw.contains("辣妹")) return "SWEET_COOL";
        if (raw.contains("静奢") || raw.contains("显白") || raw.contains("老钱")) return "QUIET_LUXURY";
        if (raw.contains("浪漫") || raw.contains("纯欲") || raw.contains("温柔")) return "ROMANTIC";
        if (raw.contains("极简") || raw.contains("通勤")) return "MINIMALIST";
        if (raw.contains("Y2K") || raw.contains("千禧")) return "Y2K";
        if (raw.contains("多巴胺")) return "DOPAMINE";
        if (raw.contains("莫兰迪")) return "MORANDI";
        return null;
    }

    private ArtworkView toView(ConsumerSocialMapper.AiArtworkRow r, String boardImageUrl,
                               List<String> candidateImageUrls, String pipelineMode, Integer qualityScore) {
        return new ArtworkView(
            String.valueOf(r.getId()), r.getPrompt(), r.getRefImageUrl(), r.getResultImageUrl(),
            r.getModelUsed(), r.getShape(), r.getStatus(), Boolean.TRUE.equals(r.getFeatured()),
            r.getCreateTime() == null ? "" : r.getCreateTime().toString(),
            boardImageUrl == null ? "" : boardImageUrl,
            candidateImageUrls == null ? List.of() : candidateImageUrls,
            pipelineMode == null ? "FAST" : pipelineMode,
            qualityScore
        );
    }

    private static final class WorkshopJob {
        final String jobId;
        final String tenantId;
        final Long consumerId;
        final Instant createdAt = Instant.now();
        volatile String status = "RUNNING";
        volatile String stage = "QUEUED";
        volatile int progress = 10;
        volatile String boardImageUrl = "";
        volatile String resultImageUrl = "";
        volatile List<String> candidateImageUrls = List.of();
        volatile ArtworkView artwork;
        volatile String errorMsg = "";

        WorkshopJob(String jobId, String tenantId, Long consumerId) {
            this.jobId = jobId;
            this.tenantId = tenantId;
            this.consumerId = consumerId;
        }

        void updateStage(String nextStage) {
            this.stage = nextStage;
            if ("STAGE1_BOARD".equals(nextStage)) this.progress = 25;
            else if ("STAGE2_HAND".equals(nextStage)) this.progress = 70;
            else if ("GENERATING".equals(nextStage)) this.progress = 40;
        }

        void markBoardReady(String url) {
            this.boardImageUrl = url;
            this.stage = "BOARD_READY";
            this.progress = 55;
        }

        void markDone(ArtworkView view, String primaryUrl, String boardUrl, List<String> candidates) {
            this.artwork = view;
            this.resultImageUrl = primaryUrl;
            this.boardImageUrl = boardUrl;
            this.candidateImageUrls = candidates;
            this.stage = "DONE";
            this.status = "DONE";
            this.progress = 100;
        }

        void markFailed(String msg) {
            this.errorMsg = msg;
            this.stage = "FAILED";
            this.status = "FAILED";
            this.progress = 100;
        }

        String stageLabel() {
            return switch (stage) {
                case "STAGE1_BOARD" -> "1/2 正在精绘 10 指工坊设计板（AI 自动补全细节中）...";
                case "BOARD_READY", "STAGE2_HAND" -> "2/2 设计板已就绪！正在自然光实拍融合上手...";
                case "TRANSPARENT_CUTOUT" -> "Seedream 5.5 正在直出 10 指原生透明底免抠 PNG...";
                case "POSTER_RENDER" -> "Seedream 5.5 正在精排小红书高定晒单海报...";
                case "GENERATING" -> "正在精绘 2K 小红书自然光实拍方案...";
                case "DONE" -> "生成完成";
                case "FAILED" -> "生成失败";
                default -> "正在解析灵感并启动生图任务...";
            };
        }

        JobView toView() {
            return new JobView(jobId, status, stage, stageLabel(), progress,
                boardImageUrl, resultImageUrl, candidateImageUrls, artwork, errorMsg);
        }
    }

    public record DecomposeLayersRequest(
        String imageUrl,
        String mode,
        @Size(max = 300) String prompt,
        Integer maxImages,
        Boolean textRecognition
    ) { }

    public record LayerItemView(
        int zIndex,
        String name,
        String description,
        String background,
        int width,
        int height,
        String imageUrl,
        List<Integer> bboxAbsolute,
        List<Integer> bboxNormalized,
        String recognizedText
    ) { }

    public record DecomposeLayersView(
        String modelUsed,
        String mode,
        int totalLayers,
        List<LayerItemView> layers
    ) { }

    public record EnhancePromptRequest(
        @Size(max = 500) String prompt,
        String shape,
        String finish,
        String designStyle,
        String refScene,
        String skinTone
    ) { }

    public record EnhancePromptView(String enhancedPrompt, boolean llmEnhanced) { }

    public record JobView(
        String jobId,
        String status,
        String stage,
        String stageLabel,
        int progress,
        String boardImageUrl,
        String resultImageUrl,
        List<String> candidateImageUrls,
        ArtworkView artwork,
        String errorMsg
    ) { }

    public record GenerateRequest(
        @Size(max = 800) String prompt,
        String refImageUrl,
        String shape,
        String creativeMode,
        String aspectRatio,
        String finish,
        String designStyle,
        String skinTone,
        String refStrategy,
        String pipelineMode,
        String preferredProvider,
        Integer candidateCount,
        String refScene,
        String handImageUrl,
        String baseBoardImageUrl,
        @Size(max = 300) String refineNote,
        String modelTier,
        Boolean transparentBackground,
        @Size(max = 80) String posterTitle,
        @Size(max = 120) String posterSubtitle
    ) {
        public GenerateRequest(String prompt, String refImageUrl, String shape) {
            this(prompt, refImageUrl, shape, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null);
        }

        public GenerateRequest(String prompt, String refImageUrl, String shape, String creativeMode,
                               String aspectRatio, String finish, String designStyle, String skinTone, String refStrategy) {
            this(prompt, refImageUrl, shape, creativeMode, aspectRatio, finish, designStyle, skinTone, refStrategy,
                null, null, null, null, null, null, null, null, null, null, null);
        }
    }

    public record BannerView(String id, String slot, String title, String subtitle, String ctaText,
                             String imageUrl, String linkUrl, String linkedProductId) {}
    public record ArtworkView(String id, String prompt, String refImageUrl, String resultImageUrl,
                              String modelUsed, String shape, String status, boolean featured, String createTime,
                              String boardImageUrl, List<String> candidateImageUrls,
                              String pipelineMode, Integer qualityScore) {}
}
