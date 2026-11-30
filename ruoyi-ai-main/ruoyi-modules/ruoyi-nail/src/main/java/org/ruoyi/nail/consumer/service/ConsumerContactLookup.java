package org.ruoyi.nail.consumer.service;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.consumer.domain.ConsumerIdentity;
import org.ruoyi.nail.consumer.mapper.ConsumerIdentityMapper;
import org.ruoyi.nail.consumer.security.ConsumerDataCipher;
import org.ruoyi.nail.payment.service.PaymentPayerResolver;

import java.util.List;

/**
 * Read-only contact lookup for other domains (payment prepay, notification delivery). Identity
 * rows are global (consumer-owned, not tenant-scoped); callers must have verified the consumer
 * relationship themselves. Values are decrypted in memory only and must never be logged.
 */
@RequiredArgsConstructor
public class ConsumerContactLookup implements PaymentPayerResolver {

    /** PHONE identities are minted without a site context, so their appId is a constant. */
    public static final String PHONE_APP_ID = "CN";

    private final ConsumerIdentityMapper identities;
    private final ConsumerDataCipher cipher;

    @Override
    public String openid(Long consumerId, String appId) {
        return externalId(consumerId, "WECHAT_OPENID", appId);
    }

    /** Latest bound phone number, or null when the consumer never bound one. */
    public String phone(Long consumerId) {
        return externalId(consumerId, "PHONE", PHONE_APP_ID);
    }

    private String externalId(Long consumerId, String type, String appId) {
        if (consumerId == null || appId == null) {
            return null;
        }
        List<ConsumerIdentity> rows = identities.listForConsumer(consumerId);
        for (ConsumerIdentity identity : rows) {
            if (type.equals(identity.getIdentityType()) && appId.equals(identity.getAppId())) {
                return cipher.decrypt("identity:" + identity.getExternalHash(), identity.getExternalCipher());
            }
        }
        return null;
    }
}
