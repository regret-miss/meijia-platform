package org.ruoyi.nail.consumer.security;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/** Randomized encryption and separately keyed, domain-separated lookup fingerprints. */
public final class ConsumerDataCipher {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final SecretKeySpec encryptionKey;
    private final SecretKeySpec indexKey;

    public ConsumerDataCipher(String encryptionKey, String indexKey) {
        this.encryptionKey = key(encryptionKey, "AES");
        this.indexKey = key(indexKey, "HmacSHA256");
        if (java.security.MessageDigest.isEqual(this.encryptionKey.getEncoded(), this.indexKey.getEncoded())) {
            throw new IllegalArgumentException("Consumer encryption and index keys must differ");
        }
    }

    public String encrypt(String purpose, String plaintext) {
        try {
            byte[] nonce = new byte[12];
            RANDOM.nextBytes(nonce);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, encryptionKey, new GCMParameterSpec(128, nonce));
            cipher.updateAAD(purpose.getBytes(StandardCharsets.UTF_8));
            byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            return "v1:" + Base64.getEncoder().encodeToString(
                ByteBuffer.allocate(nonce.length + ciphertext.length).put(nonce).put(ciphertext).array());
        } catch (GeneralSecurityException failure) {
            throw new IllegalStateException("Consumer data encryption failed", failure);
        }
    }

    public String decrypt(String purpose, String encoded) {
        try {
            if (encoded == null || !encoded.startsWith("v1:")) throw new IllegalArgumentException();
            byte[] payload = Base64.getDecoder().decode(encoded.substring(3));
            if (payload.length < 28) throw new IllegalArgumentException();
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, encryptionKey, new GCMParameterSpec(128, payload, 0, 12));
            cipher.updateAAD(purpose.getBytes(StandardCharsets.UTF_8));
            return new String(cipher.doFinal(payload, 12, payload.length - 12), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException failure) {
            throw new IllegalStateException("Consumer data authentication failed");
        }
    }

    public String fingerprint(String... values) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(indexKey);
            for (String value : values) {
                byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
                mac.update(ByteBuffer.allocate(4).putInt(bytes.length).array());
                mac.update(bytes);
            }
            return HexFormat.of().formatHex(mac.doFinal());
        } catch (GeneralSecurityException failure) {
            throw new IllegalStateException("Consumer fingerprint failed", failure);
        }
    }

    private static SecretKeySpec key(String value, String algorithm) {
        try {
            byte[] bytes = Base64.getDecoder().decode(value == null ? "" : value);
            if (bytes.length != 32) throw new IllegalArgumentException();
            return new SecretKeySpec(bytes, algorithm);
        } catch (IllegalArgumentException failure) {
            throw new IllegalArgumentException("Consumer keys must be distinct base64-encoded 32-byte keys");
        }
    }
}
