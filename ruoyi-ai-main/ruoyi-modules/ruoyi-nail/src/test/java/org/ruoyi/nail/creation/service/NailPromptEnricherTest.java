package org.ruoyi.nail.creation.service;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ruoyi.nail.creation.config.CreationProperties;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

@Tag("dev")
class NailPromptEnricherTest {

    private static final byte[] ONE_PIXEL_PNG = Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=");

    private final NailPromptEnricher enricher = new NailPromptEnricher();

    @Test
    void vagueShortPromptIsCleanedAndEnrichedWithVisualFormula() {
        String enriched = enricher.enrichForPrompt("帮我画一个小红书那种显白秋冬美甲谢谢", null, null, null);
        assertTrue(enriched.contains("designer visual execution:"));
        assertTrue(enriched.contains("caramel-amber") || enriched.contains("rose-amber"));
        assertFalse(enriched.contains("小红书那种"));
        assertFalse(enriched.contains("谢谢"));
        assertEquals("显白秋冬", enricher.cleanUserInput("帮我画个显白秋冬"));
        assertTrue(enricher.enrichChineseForUi("帮我画个显白秋冬", null, null, null, null).startsWith("以「显白秋冬」为灵感"));
    }

    @Test
    void detailedPromptWithCraftKeywordsIsPreservedIntact() {
        String detailed = "清透青提冰萃绿渐变，高密瓷白玻璃珠猫眼追光，镜面封层显手白";
        assertEquals(detailed, enricher.enrichForPrompt(detailed, "VELVET_CAT_EYE", "KOREAN_CLEAR", null));
    }

    @Test
    void ootdMatchEmptyPromptGetsOutfitPaletteFormula() {
        String enriched = enricher.enrichForPrompt("", null, null, "OOTD_MATCH");
        assertTrue(enriched.contains("uploaded outfit's exact color palette"));
    }

    @Test
    void styleAnchorLibraryMatchesShapeBucketBeforeFallingBack(@TempDir Path dir) throws Exception {
        Files.write(dir.resolve("short_korean_clear.png"), ONE_PIXEL_PNG);
        Files.write(dir.resolve("default.png"), ONE_PIXEL_PNG);

        CreationProperties props = new CreationProperties();
        props.getStyleAnchor().setEnabled(true);
        props.getStyleAnchor().setDir(dir.toString());
        StyleAnchorLibrary library = new StyleAnchorLibrary(props);

        assertEquals("short", StyleAnchorLibrary.resolveShapeBucket("SHORT_SQUOVAL"));
        assertEquals("short", StyleAnchorLibrary.resolveShapeBucket("短方圆 · 13mm"));
        assertEquals("coffin", StyleAnchorLibrary.resolveShapeBucket("COFFIN"));
        assertEquals("almond", StyleAnchorLibrary.resolveShapeBucket("ALMOND"));

        Optional<String> matched = library.resolveAnchorDataUri("SHORT_SQUOVAL", "KOREAN_CLEAR", "黄一白");
        assertTrue(matched.isPresent());
        assertTrue(matched.get().startsWith("data:image/png;base64,"));
    }
}
