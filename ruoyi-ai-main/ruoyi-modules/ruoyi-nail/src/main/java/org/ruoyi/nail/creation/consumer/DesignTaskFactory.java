package org.ruoyi.nail.creation.consumer;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.creation.config.CreationProperties;
import org.ruoyi.nail.creation.domain.CreationTask;
import org.ruoyi.nail.creation.service.CreationPromptCompiler;
import org.springframework.util.StringUtils;

@RequiredArgsConstructor
public class DesignTaskFactory {
    private final CreationProperties properties;
    private final CreationPromptCompiler prompts;

    public CreationTask create(String tenant, Long sessionId, Long taskId, DesignBriefService.InputSnapshot snapshot, String hash) {
        return create(tenant, sessionId, taskId, snapshot, hash, null, false);
    }

    public CreationTask create(String tenant, Long sessionId, Long taskId, DesignBriefService.InputSnapshot snapshot,
                               String hash, String revisionReason, boolean hasReference) {
        var input = snapshot.input();
        var task = new CreationTask();
        task.setId(taskId);
        task.setTenantId(tenant);
        task.setRequestId("consumer-design-" + taskId);
        task.setRequestHash(hash);
        task.setTitle("消费者设计会话 " + sessionId);
        task.setTaskType(hasReference ? "IMAGE_TO_IMAGE" : "TEXT_TO_IMAGE");
        task.setStatus("QUEUED");
        task.setProviderCode(properties.getProvider());
        task.setModelCode(properties.getModel());
        task.setPromptRaw(input.prompt());
        String brief = buildVisualBrief(input.prompt(), snapshot.culture(), revisionReason);
        String finishName = input.finish() == null ? null : input.finish().name();
        String styleName = input.designStyle() == null ? null : input.designStyle().name();
        String paletteLabel = input.palette() == null ? null : input.palette().label();
        String referenceStrategy = hasReference ? "KEEP_LAYOUT" : "REINTERPRET";
        task.setPromptCompiled(prompts.compile(new CreationPromptCompiler.CompileContext(
            task.getModelCode(), input.creativeMode().name(), brief, hasReference, referenceStrategy,
            input.nailShape(), finishName, styleName, "TWO_ACCENTS", "CUSTOM", paletteLabel,
            null, isMeaningfulRevision(revisionReason) ? revisionReason.trim() : null)));
        task.setPromptTemplateVersion(prompts.templateVersion(input.creativeMode().name()));
        task.setAspectRatio(input.aspectRatio());
        task.setResolution(input.resolution());
        task.setOutputCount(1);
        task.setCreativeMode(input.creativeMode().name());
        task.setNailShape(input.nailShape());
        task.setFinish(finishName == null ? "" : finishName);
        task.setDesignStyle(styleName == null ? "" : styleName);
        task.setLayoutStyle("TWO_ACCENTS");
        task.setTrendPreset("CUSTOM");
        task.setReferenceStrategy(referenceStrategy);
        task.setColorPalette(paletteLabel == null ? "" : paletteLabel);
        // Consumer ownership is the session FK; never impersonate a sys_user with a consumer id.
        task.setOperatorId(0L);
        task.setErrorCode("");
        task.setErrorMessage("");
        task.setTokenUsage(0);
        task.setEstimatedCostCent(0);
        task.setRetryCount(0);
        task.setDelFlag("0");
        return task;
    }

    /** 只提取视觉纹样与工艺锚点，剔除非遗历史长文与文化署名，避免噪声污染文生图注意力或诱发文字水印。 */
    private static String buildVisualBrief(String rawPrompt, DesignBriefService.CulturalBrief culture, String revisionReason) {
        StringBuilder sb = new StringBuilder(rawPrompt == null ? "" : rawPrompt.trim());
        if (culture != null && culture.card() != null) {
            if (StringUtils.hasText(culture.card().name())) {
                sb.append("；融入非遗纹样「").append(culture.card().name().trim()).append("」");
            }
            if (StringUtils.hasText(culture.card().description())) {
                sb.append("，视觉特征：").append(culture.card().description().trim());
            }
            if (StringUtils.hasText(culture.craftNotes())) {
                sb.append("，工艺要求：").append(culture.craftNotes().trim());
            }
        }
        if (isMeaningfulRevision(revisionReason)) {
            sb.append("；本轮微调方向：").append(revisionReason.trim());
        }
        return sb.toString();
    }

    private static boolean isMeaningfulRevision(String reason) {
        return StringUtils.hasText(reason) && !"首次设计".equals(reason.trim());
    }
}
