package org.ruoyi.nail.customer.service;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class ContactRequestHasher {
    static String action(Long contactId, String operation, Object target, String reason) {
        String canonical = contactId + "\n" + operation + "\n" + String.valueOf(target)
            + "\n" + (reason == null ? "" : reason.trim());
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }
}
