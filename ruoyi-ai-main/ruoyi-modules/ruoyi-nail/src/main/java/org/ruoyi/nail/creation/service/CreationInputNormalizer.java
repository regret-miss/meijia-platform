package org.ruoyi.nail.creation.service;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class CreationInputNormalizer {

    public static String text(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder normalized = new StringBuilder(value.length());
        value.codePoints().forEach(codePoint -> {
            if (!Character.isISOControl(codePoint) || codePoint == '\n' || codePoint == '\t') {
                normalized.appendCodePoint(codePoint);
            }
        });
        return normalized.toString().trim();
    }
}
