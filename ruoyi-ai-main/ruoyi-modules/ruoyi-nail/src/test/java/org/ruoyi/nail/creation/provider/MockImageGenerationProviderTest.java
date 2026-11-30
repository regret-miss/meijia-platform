package org.ruoyi.nail.creation.provider;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;
import org.ruoyi.nail.creation.config.CreationProperties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("dev")
class MockImageGenerationProviderTest {

    @Test
    void successAlwaysReturnsControlledPng() {
        CreationProperties properties = new CreationProperties();
        properties.setMockMode(CreationProperties.MockMode.SUCCESS);
        MockImageGenerationProvider provider = new MockImageGenerationProvider(properties);

        GeneratedImage image = provider.generate(command(0));

        assertEquals("image/png", image.mimeType());
        assertEquals(1, image.width());
        assertTrue(image.bytes().length > 0);
    }

    @Test
    void partialFailsOnlyAfterFirstOutput() {
        CreationProperties properties = new CreationProperties();
        properties.setMockMode(CreationProperties.MockMode.PARTIAL);
        MockImageGenerationProvider provider = new MockImageGenerationProvider(properties);

        provider.generate(command(0));
        assertThrows(ProviderUnavailableException.class, () -> provider.generate(command(1)));
    }

    @Test
    void failureModeAlwaysFails() {
        CreationProperties properties = new CreationProperties();
        properties.setMockMode(CreationProperties.MockMode.FAILURE);
        MockImageGenerationProvider provider = new MockImageGenerationProvider(properties);

        assertThrows(ProviderUnavailableException.class, () -> provider.generate(command(0)));
    }

    private static GenerationCommand command(int index) {
        return new GenerationCommand(1L, "tenant-a", "prompt", "mock-nail-v1", "1:1", "2K", 1L, index);
    }
}
