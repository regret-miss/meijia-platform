package org.ruoyi.nail.reception.channel.wecom;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * 企业微信回调消息加解密（官方 WXBizMsgCrypt 算法的等价实现，零第三方依赖）。
 * 明文结构：random(16B) + msg_len(4B 网络序) + msg + receiveId(corpid)。
 */
public final class WecomCrypto {

    private WecomCrypto() {
    }

    public static boolean verifySignature(String token, String timestamp, String nonce,
                                          String encrypt, String msgSignature) {
        String expected = signature(token, timestamp, nonce, encrypt);
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.US_ASCII),
            (msgSignature == null ? "" : msgSignature).getBytes(StandardCharsets.US_ASCII));
    }

    public static String signature(String token, String timestamp, String nonce, String encrypt) {
        List<String> items = new ArrayList<>();
        items.add(nullToEmpty(token));
        items.add(nullToEmpty(timestamp));
        items.add(nullToEmpty(nonce));
        items.add(nullToEmpty(encrypt));
        items.sort(String::compareTo);
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            byte[] hashed = digest.digest(String.join("", items).getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hashed.length * 2);
            for (byte value : hashed) {
                hex.append(Character.forDigit((value >> 4) & 0xF, 16));
                hex.append(Character.forDigit(value & 0xF, 16));
            }
            return hex.toString();
        } catch (Exception impossible) {
            throw new IllegalStateException("SHA-1 unavailable", impossible);
        }
    }

    /** 解密回调密文，返回纯文本消息部分；receiveId 与期望不符视为非法回包。 */
    public static String decrypt(String encryptBase64, String encodingAesKey, String expectedReceiveId) {
        byte[] cipherBytes = Base64.getDecoder().decode(nullToEmpty(encryptBase64));
        byte[] plain = crypt(cipherBytes, encodingAesKey, Cipher.DECRYPT_MODE);
        byte[] unpadded = unpad(plain);
        if (unpadded.length < 20) {
            throw new IllegalArgumentException("wecom callback plaintext too short");
        }
        int messageLength = ((unpadded[16] & 0xff) << 24) | ((unpadded[17] & 0xff) << 16)
            | ((unpadded[18] & 0xff) << 8) | (unpadded[19] & 0xff);
        if (messageLength < 0 || 20 + messageLength > unpadded.length) {
            throw new IllegalArgumentException("wecom callback message length is invalid");
        }
        String message = new String(unpadded, 20, messageLength, StandardCharsets.UTF_8);
        String receiveId = new String(unpadded, 20 + messageLength, unpadded.length - 20 - messageLength,
            StandardCharsets.UTF_8);
        if (expectedReceiveId != null && !expectedReceiveId.isBlank() && !expectedReceiveId.equals(receiveId)) {
            throw new IllegalArgumentException("wecom callback receiveId mismatch");
        }
        return message;
    }

    public static String encrypt(String plainMessage, String encodingAesKey, String receiveId) {
        byte[] message = plainMessage.getBytes(StandardCharsets.UTF_8);
        byte[] receive = receiveId.getBytes(StandardCharsets.UTF_8);
        byte[] random = new byte[16];
        new SecureRandom().nextBytes(random);
        byte[] content = new byte[16 + 4 + message.length + receive.length];
        System.arraycopy(random, 0, content, 0, 16);
        int length = message.length;
        content[16] = (byte) ((length >>> 24) & 0xff);
        content[17] = (byte) ((length >>> 16) & 0xff);
        content[18] = (byte) ((length >>> 8) & 0xff);
        content[19] = (byte) (length & 0xff);
        System.arraycopy(message, 0, content, 20, message.length);
        System.arraycopy(receive, 0, content, 20 + message.length, receive.length);
        byte[] encrypted = crypt(pad(content), encodingAesKey, Cipher.ENCRYPT_MODE);
        return Base64.getEncoder().encodeToString(encrypted);
    }

    private static byte[] crypt(byte[] input, String encodingAesKey, int mode) {
        byte[] key;
        try {
            key = Base64.getDecoder().decode(encodingAesKey + "=");
        } catch (IllegalArgumentException invalidKey) {
            throw new IllegalArgumentException("wecom encoding aes key is invalid", invalidKey);
        }
        if (key.length != 32) {
            throw new IllegalArgumentException("wecom encoding aes key must decode to 32 bytes");
        }
        try {
            Cipher cipher = Cipher.getInstance("AES/CBC/NoPadding");
            cipher.init(mode, new SecretKeySpec(key, "AES"), new IvParameterSpec(key, 0, 16));
            return cipher.doFinal(input);
        } catch (Exception failure) {
            throw new IllegalArgumentException("wecom aes operation failed: " + failure.getClass().getSimpleName(),
                failure);
        }
    }

    private static byte[] pad(byte[] content) {
        int blockSize = 32;
        int padding = blockSize - content.length % blockSize;
        byte[] padded = new byte[content.length + padding];
        System.arraycopy(content, 0, padded, 0, content.length);
        java.util.Arrays.fill(padded, content.length, padded.length, (byte) padding);
        return padded;
    }

    private static byte[] unpad(byte[] plain) {
        if (plain.length == 0) {
            throw new IllegalArgumentException("wecom callback plaintext is empty");
        }
        int padding = plain[plain.length - 1] & 0xff;
        if (padding < 1 || padding > 32 || padding > plain.length) {
            throw new IllegalArgumentException("wecom callback padding is invalid");
        }
        for (int index = plain.length - padding; index < plain.length; index++) {
            if ((plain[index] & 0xff) != padding) {
                throw new IllegalArgumentException("wecom callback padding is corrupt");
            }
        }
        byte[] content = new byte[plain.length - padding];
        System.arraycopy(plain, 0, content, 0, content.length);
        return content;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
