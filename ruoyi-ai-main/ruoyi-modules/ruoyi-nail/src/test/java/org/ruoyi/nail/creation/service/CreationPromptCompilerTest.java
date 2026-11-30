package org.ruoyi.nail.creation.service;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.nail.creation.config.CreationProperties;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("dev")
class CreationPromptCompilerTest {
    private final CreationPromptCompiler compiler =
        new CreationPromptCompiler(new CreationProperties());

    @Test
    void profileResolvesFromModelCodeAndExplicitOverride() {
        assertEquals(CreationPromptCompiler.Profile.SEEDREAM_5_PRO,
            CreationPromptCompiler.Profile.resolve("doubao-seedream-5-0-pro-250620", "auto"));
        assertEquals(CreationPromptCompiler.Profile.SEEDREAM_5_LITE,
            CreationPromptCompiler.Profile.resolve("doubao-seedream-5-0-lite-250620", "auto"));
        assertEquals(CreationPromptCompiler.Profile.SEEDREAM_4_5,
            CreationPromptCompiler.Profile.resolve("unknown-model", "4.5"));
        assertEquals(CreationPromptCompiler.Profile.SEEDREAM_4,
            CreationPromptCompiler.Profile.resolve("seedream-4-0", "auto"));
    }

    @Test
    void onHandCompileUsesXiaohongshuNaturalLightAnchorsWithoutStudioBoilerplate() {
        String prompt = compiler.compile("doubao-seedream-5-0-pro-250620", "ON_HAND",
            "香槟金猫眼配贝壳", false, "REINTERPRET", "ALMOND", "VELVET_CAT_EYE", "KOREAN_CLEAR",
            "TWO_ACCENTS", "SEA_GLASS", "奶茶色系");
        assertTrue(prompt.startsWith("Candid Xiaohongshu beauty close-up photo of one graceful natural East Asian female hand"));
        assertTrue(prompt.contains("Primary design concept: 香槟金猫眼配贝壳"));
        assertTrue(prompt.contains("medium almond nails with elegant tapered symmetry"));
        assertTrue(prompt.contains("velvet magnetic cat-eye"));
        assertTrue(prompt.contains("contemporary Korean sheer nail art"));
        assertTrue(prompt.contains("intentional hero accent nails"));
        assertTrue(prompt.contains("translucent sea-glass blue jelly"));
        assertTrue(prompt.contains("Color palette: 奶茶色系"));
        assertTrue(prompt.contains("Soft natural side window daylight"));
        assertFalse(prompt.contains("two elegant natural female hands"));
        assertFalse(prompt.contains("ivory silk backdrop"));
        assertFalse(prompt.contains("studio light"));
    }

    @Test
    void designBoardUsesBoardPreambleAndUnknownOptionalKeysAreOmitted() {
        String prompt = compiler.compile("doubao-seedream-5-0-pro-250620", "DESIGN_BOARD", "", false, null,
            "NOT_A_SHAPE", "NOT_A_FINISH", "NOT_A_STYLE", "NOT_A_LAYOUT", "NOT_A_TREND", null);
        assertTrue(prompt.startsWith("Boutique nail atelier design board"));
        assertTrue(prompt.contains("short almond nails with a refined natural apex"));
        assertFalse(prompt.contains("NOT_A_SHAPE"));
        assertFalse(prompt.contains("NOT_A_FINISH"));
        assertFalse(prompt.contains("Primary design concept"));
        assertFalse(prompt.contains("Material execution:"));
        assertFalse(prompt.contains("Art direction:"));
    }

    @Test
    void referenceStrategyAddsDedicatedInstruction() {
        String prompt = compiler.compile("doubao-seedream-4-0-250620", "ON_HAND", "参考图配色", true,
            "KEEP_PALETTE", "ALMOND", "JELLY", "MINIMALIST", "UNIFIED", "MILKY_WHITE", null);
        assertTrue(prompt.contains("Use the reference image for its color relationships"));
    }

    @Test
    void singleNailFramesCompleteSubjectWithoutReplacingDesignOrMaterial() {
        String prompt = compiler.compile("doubao-seedream-5-0-260128", "SINGLE_NAIL", "青绿金枝白花",
            false, "REINTERPRET", "SQUARE", "VELVET_CAT_EYE", "QUIET_LUXURY", "UNIFIED", "CUSTOM", "青绿、米白");
        assertTrue(prompt.startsWith("Exactly one isolated press-on nail"));
        assertTrue(prompt.contains("Primary design concept: 青绿金枝白花"));
        assertTrue(prompt.contains("modern square nails with precise straight edges"));
        assertTrue(prompt.contains("velvet magnetic cat-eye"));
        assertTrue(prompt.contains("Palette: 青绿、米白"));
        assertTrue(prompt.contains("approximately 90 percent"));
        assertTrue(prompt.contains("never by stretching or widening the nail"));
        assertTrue(prompt.contains("rounded cuticle edge fully inside the frame"));
        assertTrue(prompt.contains("avoid broad white glare bands"));
        assertFalse(prompt.contains("12 percent empty margin"));
        assertFalse(prompt.contains("ten-nail set"));
    }

    @Test
    void onlySingleNailUsesRevisionSuffixAndConfiguredBaseIsPreserved() {
        CreationProperties configured = new CreationProperties();
        configured.setPromptTemplateVersion("custom-template");
        CreationPromptCompiler custom = new CreationPromptCompiler(configured);
        assertEquals("custom-template-single-nail-v2", custom.templateVersion("SINGLE_NAIL"));
        assertEquals("custom-template", custom.templateVersion("ON_HAND"));
        assertEquals("custom-template", custom.templateVersion("DESIGN_BOARD"));
        assertEquals("custom-template", custom.templateVersion(null));
    }

    @Test
    void singleNailGlossAndFallbackUseEdgeHighlightsInsteadOfBroadGlare() {
        for (String finish : new String[] {"GLOSSY_GEL", null, "UNKNOWN"}) {
            String prompt = compiler.compile(null, "SINGLE_NAIL", null, false, null,
                "SQUARE", finish, null, null, null, null);
            assertTrue(prompt.indexOf("approximately 90 percent") < prompt.indexOf("Primary design concept"));
            assertTrue(prompt.contains("glossy salon gel with restrained fine edge highlights"));
            assertFalse(prompt.contains("crisp curved specular highlights"));
            assertFalse(prompt.contains("UNKNOWN"));
        }
    }

    @Test
    void promptDirectorOverridesOnHandPromptAndSkipsSingleNail() {
        CreationProperties properties = new CreationProperties();
        CreationPromptDirector stubDirector = new CreationPromptDirector(properties, null, null) {
            @Override
            public Optional<String> direct(CreationPromptCompiler.CompileContext context) {
                return Optional.of("Directed Xiaohongshu close-up photo of sheer jade cat-eye almond nails.");
            }
        };
        CreationPromptCompiler directedCompiler = new CreationPromptCompiler(properties, stubDirector);
        String onHand = directedCompiler.compile(new CreationPromptCompiler.CompileContext(
            "seedream-5-0-pro", "ON_HAND", "青提猫眼", false, null,
            "ALMOND", "VELVET_CAT_EYE", null, null, null, null, "黄一白", null));
        assertEquals("Directed Xiaohongshu close-up photo of sheer jade cat-eye almond nails.", onHand);

        String singleNail = directedCompiler.compile(new CreationPromptCompiler.CompileContext(
            "seedream-5-0-pro", "SINGLE_NAIL", "青提猫眼", false, null,
            "ALMOND", "VELVET_CAT_EYE", null, null, null, null, null, null));
        assertTrue(singleNail.startsWith("Exactly one isolated press-on nail"));
    }
}
