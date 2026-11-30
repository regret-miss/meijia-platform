package org.ruoyi.nail.creation.provider;

public interface ImageGenerationProvider {
    String providerCode();
    GeneratedImage generate(GenerationCommand command);
}
