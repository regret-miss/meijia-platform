package org.ruoyi.nail.customer.service;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.ruoyi.nail.customer.dto.CreateCustomerPreferenceRequest;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class PreferenceRequestHasher {
    static String create(Long customerId, CreateCustomerPreferenceRequest request) {
        return hash(customerId + "\nCREATE\n" + clean(request.preferenceKey()).toUpperCase() + "\n"
            + clean(request.preferenceValue()) + "\n" + clean(request.sourceType()).toUpperCase() + "\n"
            + clean(request.sourceChannel()).toUpperCase() + "\n" + clean(request.sourceReference()));
    }

    static String revoke(Long customerId, Long preferenceId, String reason) {
        return hash(customerId + "\nREVOKE\n" + preferenceId + "\n" + reason);
    }

    private static String hash(String canonical) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
