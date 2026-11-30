package org.ruoyi.nail.creation.provider;

import java.util.List;
import java.util.Objects;

public record GenerationCommand(
    Long taskId,
    String tenantId,
    String prompt,
    String modelCode,
    String aspectRatio,
    String resolution,
    Long seed,
    int outputIndex,
    GenerationModelCall modelCall,
    List<String> referenceDataUris,
    String background,
    String outputFormat
) {
    public GenerationCommand(Long taskId, String tenantId, String prompt, String modelCode, String aspectRatio,
                             String resolution, Long seed, int outputIndex, GenerationModelCall modelCall,
                             List<String> referenceDataUris) {
        this(taskId, tenantId, prompt, modelCode, aspectRatio, resolution, seed, outputIndex, modelCall,
            referenceDataUris, null, null);
    }

    public GenerationCommand(Long taskId, String tenantId, String prompt, String modelCode, String aspectRatio,
                             String resolution, Long seed, int outputIndex, GenerationModelCall modelCall) {
        this(taskId, tenantId, prompt, modelCode, aspectRatio, resolution, seed, outputIndex, modelCall,
            List.of(), null, null);
    }

    public GenerationCommand(Long taskId, String tenantId, String prompt, String modelCode, String aspectRatio,
                             String resolution, Long seed, int outputIndex) {
        this(taskId, tenantId, prompt, modelCode, aspectRatio, resolution, seed, outputIndex,
            GenerationModelCall.DIRECT, List.of(), null, null);
    }

    public GenerationCommand {
        Objects.requireNonNull(modelCall);
        referenceDataUris = referenceDataUris == null ? List.of() : List.copyOf(referenceDataUris);
    }

    public boolean wantsTransparentBackground() {
        return "transparent".equalsIgnoreCase(background);
    }
}
