package org.ruoyi.nail.creation.provider;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.creation.config.CreationProperties;
import org.springframework.stereotype.Component;

import java.util.Base64;

@Component
@RequiredArgsConstructor
public class MockImageGenerationProvider implements ImageGenerationProvider {

    private static final byte[] ONE_PIXEL_PNG = Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=");

    private final CreationProperties properties;

    @Override
    public String providerCode() {
        return "mock";
    }

    @Override
    public GeneratedImage generate(GenerationCommand command) {
        return command.modelCall().invoke(providerCode(), command.modelCode(), () -> generateMock(command));
    }

    private GeneratedImage generateMock(GenerationCommand command) {
        CreationProperties.MockMode mode = properties.getMockMode();
        if (mode == CreationProperties.MockMode.FAILURE
            || (mode == CreationProperties.MockMode.PARTIAL && command.outputIndex() > 0)) {
            throw new ProviderUnavailableException("Configured mock provider failure");
        }
        return new GeneratedImage(ONE_PIXEL_PNG, "image/png", 1, 1);
    }
}
