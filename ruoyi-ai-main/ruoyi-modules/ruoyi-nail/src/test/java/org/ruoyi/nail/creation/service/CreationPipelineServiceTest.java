package org.ruoyi.nail.creation.service;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ruoyi.nail.creation.config.CreationProperties;
import org.ruoyi.nail.creation.provider.GeneratedImage;
import org.ruoyi.nail.creation.provider.GenerationCommand;
import org.ruoyi.nail.creation.provider.ImageGenerationProvider;
import org.ruoyi.nail.creation.provider.VolcengineImageProvider;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

@Tag("dev")
class CreationPipelineServiceTest {

    private static final byte[] ONE_PIXEL_PNG = Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=");

    @Test
    void twoStageModeGeneratesBoardFirstThenTransfersToHandWithStyleAnchor(@TempDir Path anchorDir) throws Exception {
        Files.write(anchorDir.resolve("quiet_luxury.png"), ONE_PIXEL_PNG);

        CreationProperties props = new CreationProperties();
        props.setProvider(VolcengineImageProvider.PROVIDER_CODE);
        props.setPromptProfile("seedream-5-pro");
        props.getStyleAnchor().setEnabled(true);
        props.getStyleAnchor().setDir(anchorDir.toString());

        List<GenerationCommand> commands = new CopyOnWriteArrayList<>();
        ImageGenerationProvider spy = new ImageGenerationProvider() {
            @Override
            public String providerCode() {
                return VolcengineImageProvider.PROVIDER_CODE;
            }

            @Override
            public GeneratedImage generate(GenerationCommand command) {
                commands.add(command);
                return new GeneratedImage(ONE_PIXEL_PNG, "image/png", 1728, 2304);
            }
        };

        CreationPipelineService pipeline = new CreationPipelineService(
            props, new CreationPromptCompiler(props), new StyleAnchorLibrary(props),
            new CreationQualityJudge(props, null, null), List.of(spy));

        var result = pipeline.execute(new CreationPipelineService.PipelineRequest(
            "000000", "湘绣缠枝莲", "ON_HAND", "3:4", "ALMOND", "MILK_BATH", "QUIET_LUXURY",
            null, "黄一白", "KEEP_PALETTE", null,
            CreationPipelineService.PipelineMode.STUDIO_2STAGE, null, null, 1));

        assertEquals("STUDIO_2STAGE", result.pipelineMode());
        assertNotNull(result.primaryImage());
        assertNotNull(result.boardImage());
        assertEquals(2, commands.size());
        assertEquals("1:1", commands.get(0).aspectRatio());
        assertTrue(commands.get(0).prompt().contains("graduated naturally in width"));
        assertEquals("3:4", commands.get(1).aspectRatio());
        assertEquals(2, commands.get(1).referenceDataUris().size());
        assertTrue(commands.get(1).prompt().contains("second reference image strictly for natural hand pose"));
    }

    @Test
    void bestOfNPicksHighestVlmScoreAndRetriesWhenBelowPassThreshold() {
        CreationProperties props = new CreationProperties();
        props.setProvider(VolcengineImageProvider.PROVIDER_CODE);
        props.getQualityGate().setEnabled(true);
        props.getQualityGate().setPassScore(80);
        props.getQualityGate().setMaxAutoRetries(1);

        List<GenerationCommand> commands = new CopyOnWriteArrayList<>();
        ImageGenerationProvider spy = new ImageGenerationProvider() {
            @Override
            public String providerCode() {
                return VolcengineImageProvider.PROVIDER_CODE;
            }

            @Override
            public GeneratedImage generate(GenerationCommand command) {
                commands.add(command);
                return new GeneratedImage(ONE_PIXEL_PNG, "image/png", 1728, 2304);
            }
        };

        AtomicInteger evalCount = new AtomicInteger(0);
        CreationQualityJudge stubJudge = new CreationQualityJudge(props, null, null) {
            @Override
            public Optional<QualityVerdict> evaluate(GeneratedImage image, String creativeMode, String userPrompt) {
                int n = evalCount.incrementAndGet();
                if (n <= 2) {
                    return Optional.of(new QualityVerdict(65, 18, 20, 15, 12, false, "slightly stiff thumb",
                        "keep thumb relaxed and naturally angled"));
                }
                return Optional.of(new QualityVerdict(92, 28, 28, 22, 14, true, "", ""));
            }
        };

        CreationPipelineService pipeline = new CreationPipelineService(
            props, new CreationPromptCompiler(props), new StyleAnchorLibrary(props), stubJudge, List.of(spy));

        var result = pipeline.execute(new CreationPipelineService.PipelineRequest(
            "000000", "青提玻璃珠猫眼", "ON_HAND", "3:4", "ALMOND", "VELVET_CAT_EYE", "KOREAN_CLEAR",
            null, "黄一白", "KEEP_PALETTE", null,
            CreationPipelineService.PipelineMode.BEST_OF_N, null, null, 2));

        assertEquals(3, commands.size());
        assertTrue(commands.get(2).prompt().contains("Quality correction: keep thumb relaxed"));
        assertNotNull(result.qualityVerdict());
        assertEquals(92, result.qualityVerdict().totalScore());
        assertTrue(result.qualityVerdict().pass());
    }

    @Test
    void qualityJudgeParsesJsonVerdictAndRejectsBadAnatomy() {
        var parsed = CreationQualityJudge.parseVerdict(
            "```json\n{\"anatomyScore\":15,\"realismScore\":28,\"fidelityScore\":22,\"cleanlinessScore\":14,\"totalScore\":79,\"defects\":\"extra finger\",\"retryHint\":\"strictly five fingers\"}\n```",
            75);
        assertTrue(parsed.isPresent());
        assertEquals(79, parsed.get().totalScore());
        assertFalse(parsed.get().pass());
        assertEquals("strictly five fingers", parsed.get().retryHint());
    }

    @Test
    void hybridPro55RoutesStage1To50ProAndStage2To55() {
        CreationProperties props = new CreationProperties();
        props.setProvider(VolcengineImageProvider.PROVIDER_CODE);
        props.getVolcengine().setModel("doubao-seedream-5-5-261028");
        props.getVolcengine().setProModel("doubao-seedream-5-0-pro-260628");
        props.getVolcengine().setEditModel("doubao-seedream-5-5-261028");

        List<GenerationCommand> commands = new CopyOnWriteArrayList<>();
        ImageGenerationProvider spy = new ImageGenerationProvider() {
            @Override
            public String providerCode() {
                return VolcengineImageProvider.PROVIDER_CODE;
            }

            @Override
            public GeneratedImage generate(GenerationCommand command) {
                commands.add(command);
                return new GeneratedImage(ONE_PIXEL_PNG, "image/png", 1728, 2304);
            }
        };

        CreationPipelineService pipeline = new CreationPipelineService(
            props, new CreationPromptCompiler(props), new StyleAnchorLibrary(props),
            new CreationQualityJudge(props, null, null), List.of(spy));

        var result = pipeline.execute(new CreationPipelineService.PipelineRequest(
            "000000", "显白秋冬", "ON_HAND", "3:4", "SHORT_SQUOVAL", null, "QUIET_LUXURY",
            null, "黄一白", "KEEP_PALETTE", null,
            CreationPipelineService.PipelineMode.STUDIO_2STAGE, null, null, 1,
            "STYLE_REMIX", null, null, null, "HYBRID_PRO_55", false, null, null, "短方圆 · 13mm"));

        assertEquals(2, commands.size());
        assertEquals("doubao-seedream-5-0-pro-260628", commands.get(0).modelCode());
        assertEquals("doubao-seedream-5-5-261028", commands.get(1).modelCode());
        assertEquals("doubao-seedream-5-0-pro-260628 -> doubao-seedream-5-5-261028", result.modelUsed());
    }

    @Test
    void transparentBoardModeForcesSeedream55WithAlphaChannel() {
        CreationProperties props = new CreationProperties();
        props.setProvider(VolcengineImageProvider.PROVIDER_CODE);
        props.getVolcengine().setLayerModel("doubao-seedream-5-5-261028");

        List<GenerationCommand> commands = new CopyOnWriteArrayList<>();
        ImageGenerationProvider spy = new ImageGenerationProvider() {
            @Override
            public String providerCode() {
                return VolcengineImageProvider.PROVIDER_CODE;
            }

            @Override
            public GeneratedImage generate(GenerationCommand command) {
                commands.add(command);
                return new GeneratedImage(ONE_PIXEL_PNG, "image/png", 2048, 2048);
            }
        };

        CreationPipelineService pipeline = new CreationPipelineService(
            props, new CreationPromptCompiler(props), new StyleAnchorLibrary(props),
            new CreationQualityJudge(props, null, null), List.of(spy));

        var result = pipeline.execute(new CreationPipelineService.PipelineRequest(
            "000000", "焦糖猫眼", "TRANSPARENT_BOARD", "1:1", "ALMOND", "VELVET_CAT_EYE", "QUIET_LUXURY",
            null, null, "KEEP_PALETTE", null,
            CreationPipelineService.PipelineMode.FAST, null, null, 1,
            "STYLE_REMIX", null, null, null, "SEEDREAM_5_0_PRO", true, null, null, "杏仁甲 · 16mm"));

        assertEquals(1, commands.size());
        assertEquals("doubao-seedream-5-5-261028", commands.get(0).modelCode());
        assertTrue(commands.get(0).wantsTransparentBackground());
        assertEquals("png", commands.get(0).outputFormat());
        assertEquals("SEEDREAM_55_TRANSPARENT", result.pipelineMode());
    }
}
