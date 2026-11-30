package org.ruoyi.nail.creation.provider;

import java.util.Arrays;

public record GeneratedImage(byte[] bytes, String mimeType, int width, int height) {

    public GeneratedImage {
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException("generated image bytes must not be empty");
        }
        bytes = Arrays.copyOf(bytes, bytes.length);
    }

    @Override
    public byte[] bytes() {
        return Arrays.copyOf(bytes, bytes.length);
    }
}
