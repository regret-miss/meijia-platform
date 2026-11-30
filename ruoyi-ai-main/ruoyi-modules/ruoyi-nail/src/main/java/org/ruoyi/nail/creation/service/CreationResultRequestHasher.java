package org.ruoyi.nail.creation.service;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.ruoyi.nail.creation.dto.AdoptCreationResultRequest;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class CreationResultRequestHasher {
    static String reject(Long resultId, String reason) {
        return sha256(resultId + "\nREJECT\n" + clean(reason));
    }

    static String adopt(Long resultId, AdoptCreationResultRequest request) {
        List<String> tags = request.getTags() == null ? List.of()
            : request.getTags().stream().map(CreationResultRequestHasher::clean).distinct().toList();
        String canonical = String.join("\n",
            String.valueOf(resultId), "ADOPT", clean(request.getName()), clean(request.getCategory()),
            clean(request.getStyle()), clean(request.getColorFamily()), clean(request.getNailShape()),
            clean(request.getCraft()), String.join("\u001f", tags), clean(request.getCopyrightStatus()),
            String.valueOf(request.getAiUsable()), clean(request.getStatus()), clean(request.getReviewNote()));
        return sha256(canonical);
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }
}

