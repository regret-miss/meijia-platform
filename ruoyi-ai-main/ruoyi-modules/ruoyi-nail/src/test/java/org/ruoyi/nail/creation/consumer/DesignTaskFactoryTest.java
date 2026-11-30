package org.ruoyi.nail.creation.consumer;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.nail.creation.config.CreationProperties;
import org.ruoyi.nail.creation.domain.enums.CreativeMode;
import org.ruoyi.nail.creation.service.CreationPromptCompiler;
import org.ruoyi.nail.culture.domain.LicenseTerms;
import org.ruoyi.nail.culture.service.CultureContentTypes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("dev")
class DesignTaskFactoryTest {
    @Test
    void singleNailConsumerTaskUsesSameCompiledRevisionAsAdmin() {
        var properties = new CreationProperties();
        properties.setPromptTemplateVersion("custom-template");
        var compiler = new CreationPromptCompiler(properties);
        var task = new DesignTaskFactory(properties, compiler).create("tenant-a", 10L, 20L,
            snapshot(CreativeMode.SINGLE_NAIL), "request-hash");

        assertEquals("custom-template-single-nail-v2", task.getPromptTemplateVersion());
        assertEquals(compiler.compile(properties.getModel(), "SINGLE_NAIL", "青绿金枝白花", false,
            "REINTERPRET", "SQUARE", "GLOSSY_GEL", "QUIET_LUXURY", "TWO_ACCENTS", "CUSTOM", "玉绿、米白"),
            task.getPromptCompiled());
        assertEquals("青绿金枝白花", task.getPromptRaw());
        assertEquals("tenant-a", task.getTenantId());
        assertEquals(0L, task.getOperatorId());
        assertEquals("2K", task.getResolution());
        assertEquals(1, task.getOutputCount());
    }

    @Test
    void otherConsumerModesKeepTheirTemplateAndComposition() {
        var properties = new CreationProperties();
        var factory = new DesignTaskFactory(properties, new CreationPromptCompiler(properties));
        for (CreativeMode mode : new CreativeMode[] {CreativeMode.ON_HAND, CreativeMode.DESIGN_BOARD}) {
            var task = factory.create("tenant-a", 10L, 20L, snapshot(mode), "request-hash");
            assertEquals(properties.getPromptTemplateVersion(), task.getPromptTemplateVersion());
            assertFalse(task.getPromptCompiled().contains("approximately 90 percent"));
            assertTrue(task.getPromptCompiled().contains("Primary design concept: 青绿金枝白花"));
        }
    }

    @Test
    void optionalFieldsAreNotForcedToConflictingDefaultsAndCulturalStoryTextIsStripped() {
        var properties = new CreationProperties();
        var factory = new DesignTaskFactory(properties, new CreationPromptCompiler(properties));
        var card = new CultureContentTypes.PublicCard(
            "100", "200", "湘绣缠枝莲", "细金丝刺绣莲瓣纹样",
            new CultureContentTypes.Story("湘绣故事", "这是很长的非遗历史背景叙事文本", "湖南省非遗馆", "署名权利人ABC"),
            "content-hash");
        var culture = new DesignBriefService.CulturalBrief(
            card, "线条细腻克制", 1L, "hash", "CN", LicenseTerms.Channel.H5);
        var input = new ConsumerDesignTypes.Create(1L, 100L, "暗黑甜酷风", CreativeMode.ON_HAND, "ALMOND", "3:4", "2K",
            null, null, null);
        var task = factory.create("tenant-a", 10L, 20L,
            new DesignBriefService.InputSnapshot(1, "site-a", input, "hand-hash", culture),
            "request-hash", "金丝再细一点", true);

        assertEquals("IMAGE_TO_IMAGE", task.getTaskType());
        assertEquals("KEEP_LAYOUT", task.getReferenceStrategy());
        assertTrue(task.getPromptCompiled().contains("湘绣缠枝莲"));
        assertTrue(task.getPromptCompiled().contains("金丝再细一点"));
        assertFalse(task.getPromptCompiled().contains("这是很长的非遗历史背景叙事文本"));
        assertFalse(task.getPromptCompiled().contains("署名权利人ABC"));
        assertFalse(task.getPromptCompiled().contains("裸色、奶白"));
        assertFalse(task.getPromptCompiled().contains("quiet luxury"));
    }

    private static DesignBriefService.InputSnapshot snapshot(CreativeMode mode) {
        var input = new ConsumerDesignTypes.Create(1L, null, "青绿金枝白花", mode, "SQUARE", "1:1", "2K",
            ConsumerDesignTypes.Finish.GLOSSY_GEL, ConsumerDesignTypes.DesignStyle.QUIET_LUXURY,
            ConsumerDesignTypes.Palette.JADE);
        return new DesignBriefService.InputSnapshot(1, "site-a", input, "hand-hash", null);
    }
}
