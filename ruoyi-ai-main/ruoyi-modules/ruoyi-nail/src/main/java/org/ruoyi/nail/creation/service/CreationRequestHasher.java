package org.ruoyi.nail.creation.service;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.ruoyi.nail.creation.dto.CreateCreationTaskRequest;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class CreationRequestHasher {

    public static String hash(CreateCreationTaskRequest request) {
        String canonical = String.join("\n",
            value(request.getTaskType()),
            CreationInputNormalizer.text(request.getPrompt()),
            CreationInputNormalizer.text(request.getTitle()),
            value(request.getAspectRatio()), value(request.getResolution()), value(request.getOutputCount()),
            value(request.getReferenceAssetId()), value(request.getStyleReferenceId()), value(request.getSeed()),
            value(request.getCreativeMode()), value(request.getNailShape()), value(request.getFinish()),
            value(request.getDesignStyle()), value(request.getLayoutStyle()), value(request.getTrendPreset()),
            value(request.getReferenceStrategy()), CreationInputNormalizer.text(request.getColorPalette()));
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }

    private static String value(Object value) {
        return value == null ? "" : value.toString();
    }
}
