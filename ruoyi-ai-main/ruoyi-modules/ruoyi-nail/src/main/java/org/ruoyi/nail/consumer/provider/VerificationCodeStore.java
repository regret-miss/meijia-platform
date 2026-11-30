package org.ruoyi.nail.consumer.provider;

public interface VerificationCodeStore {
    void checkSendRate(String phoneHash, String networkHash);
    void put(String challengeKey, String codeHash);
    boolean consume(String challengeKey, String codeHash);
    void delete(String challengeKey);
}
