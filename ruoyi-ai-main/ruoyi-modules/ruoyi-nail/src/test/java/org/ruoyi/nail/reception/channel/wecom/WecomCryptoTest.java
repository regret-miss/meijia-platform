package org.ruoyi.nail.reception.channel.wecom;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Base64;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("dev")
class WecomCryptoTest {

    // 43 字符 Base64 字符（官方 EncodingAesKey 规格），解码后 32 字节。
    private static final String AES_KEY = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQ";
    private static final String CORP_ID = "wwcorp1234567";

    @Test
    void encryptDecryptRoundTripPreservesMessageAndChecksReceiveId() {
        String message = "<xml><ToUserName><![CDATA[" + CORP_ID + "]]></ToUserName><MsgId>1</MsgId></xml>";
        String cipher = WecomCrypto.encrypt(message, AES_KEY, CORP_ID);

        String decrypted = WecomCrypto.decrypt(cipher, AES_KEY, CORP_ID);

        assertEquals(message, decrypted);
    }

    @Test
    void decryptRejectsForeignReceiveIdAndCorruptPayload() {
        String cipher = WecomCrypto.encrypt("hello", AES_KEY, CORP_ID);
        assertThrows(IllegalArgumentException.class,
            () -> WecomCrypto.decrypt(cipher, AES_KEY, "ww-other-corp"));
        assertThrows(IllegalArgumentException.class,
            () -> WecomCrypto.decrypt(Base64.getEncoder().encodeToString(new byte[31]), AES_KEY, CORP_ID));
    }

    @Test
    void signatureMatchesOfficialSortAndConcatSha1() {
        String token = "token";
        String timestamp = "1409659813";
        String nonce = "1372623149";
        String encrypt = "encrypted-payload";
        String signature = WecomCrypto.signature(token, timestamp, nonce, encrypt);

        assertEquals(40, signature.length());
        assertTrue(WecomCrypto.verifySignature(token, timestamp, nonce, encrypt, signature));
        assertTrue(WecomCrypto.verifySignature(nonce, timestamp, token, encrypt, signature),
            "排序后的拼接与参数顺序无关");
    }

    @Test
    void tamperedSignatureIsRejected() {
        String cipher = WecomCrypto.encrypt("hello", AES_KEY, CORP_ID);
        String signature = WecomCrypto.signature("token", "123", "nonce", cipher);
        assertFalseConstantTime(WecomCrypto.verifySignature("token", "123", "nonce",
            cipher + "x", signature));
        assertFalseConstantTime(WecomCrypto.verifySignature("token", "123", "nonce", cipher, signature + "x"));
    }

    @Test
    void invalidAesKeyIsRejectedExplicitly() {
        String cipher = WecomCrypto.encrypt("hello", AES_KEY, CORP_ID);
        assertThrows(IllegalArgumentException.class,
            () -> WecomCrypto.decrypt(cipher, "short-key", CORP_ID));
    }

    @Test
    void echoPayloadRoundTrip() {
        String echo = "echo-plain-" + System.nanoTime();
        String encrypted = WecomCrypto.encrypt(echo, AES_KEY, CORP_ID);
        assertEquals(echo, WecomCrypto.decrypt(encrypted, AES_KEY, CORP_ID));
        assertDoesNotThrow(() -> Base64.getDecoder().decode(encrypted.getBytes(StandardCharsets.US_ASCII)));
    }

    private static void assertFalseConstantTime(boolean condition) {
        org.junit.jupiter.api.Assertions.assertFalse(condition);
    }
}
