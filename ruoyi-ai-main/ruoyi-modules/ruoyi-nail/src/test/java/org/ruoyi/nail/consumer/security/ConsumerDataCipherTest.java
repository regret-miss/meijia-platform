package org.ruoyi.nail.consumer.security;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import java.util.Base64;
import java.util.Arrays;
import static org.junit.jupiter.api.Assertions.*;

@Tag("dev")
class ConsumerDataCipherTest {
    public static ConsumerDataCipher cipher() {
        byte[] indexKey = new byte[32];
        Arrays.fill(indexKey, (byte) 7);
        return new ConsumerDataCipher(Base64.getEncoder().encodeToString(new byte[32]),
            Base64.getEncoder().encodeToString(indexKey));
    }

    @Test void ciphertextIsRandomAndAuthenticatedToItsOwner() {
        var cipher = cipher();
        String encrypted = cipher.encrypt("address:consumer-1", "长沙市测试地址");
        assertEquals("长沙市测试地址", cipher.decrypt("address:consumer-1", encrypted));
        assertNotEquals(encrypted, cipher.encrypt("address:consumer-1", "长沙市测试地址"));
        assertThrows(IllegalStateException.class, () -> cipher.decrypt("address:consumer-2", encrypted));
        byte[] corrupted = Base64.getDecoder().decode(encrypted.substring(3));
        corrupted[15] ^= 1;
        assertThrows(IllegalStateException.class, () -> cipher.decrypt("address:consumer-1", "v1:" + Base64.getEncoder().encodeToString(corrupted)));
    }

    @Test void fingerprintsAreStableButUnambiguousAcrossDomainsAndBoundaries() {
        var cipher = cipher();
        assertEquals(cipher.fingerprint("identity", "abc"), cipher.fingerprint("identity", "abc"));
        assertNotEquals(cipher.fingerprint("identity", "abc"), cipher.fingerprint("sms", "abc"));
        assertNotEquals(cipher.fingerprint("ab", "c"), cipher.fingerprint("a", "bc"));
    }

    @Test void rejectsMissingWeakOrReusedKeysAndUnknownCiphertextVersions() {
        String key = Base64.getEncoder().encodeToString(new byte[32]);
        assertThrows(IllegalArgumentException.class, () -> new ConsumerDataCipher(null, key));
        assertThrows(IllegalArgumentException.class, () -> new ConsumerDataCipher("abc", key));
        assertThrows(IllegalArgumentException.class, () -> new ConsumerDataCipher(key, key));
        assertThrows(IllegalStateException.class, () -> cipher().decrypt("purpose", "v2:untrusted"));
    }
}
