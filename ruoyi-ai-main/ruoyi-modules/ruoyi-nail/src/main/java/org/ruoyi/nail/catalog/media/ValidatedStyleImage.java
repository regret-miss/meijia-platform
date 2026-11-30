package org.ruoyi.nail.catalog.media;

public record ValidatedStyleImage(
    byte[] originalBytes,
    byte[] thumbnailBytes,
    String mimeType,
    String extension,
    int width,
    int height,
    String sha256
) {
}
