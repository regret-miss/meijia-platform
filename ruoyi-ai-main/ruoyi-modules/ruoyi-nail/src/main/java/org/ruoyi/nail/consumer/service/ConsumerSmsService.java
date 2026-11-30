package org.ruoyi.nail.consumer.service;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.consumer.domain.VerifiedIdentity;
import org.ruoyi.nail.consumer.provider.SmsCodeSender;
import org.ruoyi.nail.consumer.provider.VerificationCodeStore;
import org.ruoyi.nail.consumer.security.ConsumerDataCipher;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import java.security.SecureRandom;
import java.util.Locale;

@RequiredArgsConstructor
public class ConsumerSmsService {
    public enum Scene { LOGIN, BIND, MERGE }
    private static final SecureRandom RANDOM = new SecureRandom();
    private final VerificationCodeStore store;
    private final SmsCodeSender sender;
    private final ConsumerDataCipher cipher;

    /** 返回值为 dev 回显通道下的验证码原文，真实通道路径返回 null。 */
    public String send(String phone, Scene scene, String siteKey, Long consumerId, String networkHash) {
        validate(phone, scene, consumerId);
        store.checkSendRate(cipher.fingerprint("phone", phone), networkHash);
        String key = key(phone, scene, siteKey, consumerId);
        String code = String.format(Locale.ROOT, "%06d", RANDOM.nextInt(1_000_000));
        store.put(key, cipher.fingerprint("sms-code", key, code));
        try {
            return sender.send(phone, code);
        } catch (RuntimeException failure) {
            store.delete(key);
            throw failure;
        }
    }

    public VerifiedIdentity verify(String phone, String code, Scene scene, String siteKey, Long consumerId) {
        validate(phone, scene, consumerId);
        if (code == null || !code.matches("[0-9]{6}")) {
            throw new NailBusinessException(NailErrorCode.CONSUMER_VERIFICATION_FAILED);
        }
        String key = key(phone, scene, siteKey, consumerId);
        if (!store.consume(key, cipher.fingerprint("sms-code", key, code))) {
            throw new NailBusinessException(NailErrorCode.CONSUMER_VERIFICATION_FAILED);
        }
        return new VerifiedIdentity(VerifiedIdentity.Type.PHONE, "CN", phone);
    }

    private String key(String phone, Scene scene, String siteKey, Long consumerId) {
        return "nail:consumer:sms:challenge:" + cipher.fingerprint("sms", phone, scene.name(), siteKey,
            consumerId == null ? "anonymous" : consumerId.toString());
    }

    private static void validate(String phone, Scene scene, Long consumerId) {
        if (phone == null || !phone.matches("1[3-9][0-9]{9}") || scene == null
            || (scene != Scene.LOGIN && consumerId == null)) {
            throw new NailBusinessException(NailErrorCode.CONSUMER_VERIFICATION_FAILED);
        }
    }
}
