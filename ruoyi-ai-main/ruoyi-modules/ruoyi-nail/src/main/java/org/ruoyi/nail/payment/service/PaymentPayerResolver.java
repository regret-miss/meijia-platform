package org.ruoyi.nail.payment.service;

/**
 * Resolves the payer identity a channel needs to collect money from a consumer (JSAPI prepay
 * requires the buyer's OpenID). Implemented by the consumer domain; the payment domain only sees
 * this seam, never consumer tables. Tenant ownership of the order is verified by the caller.
 */
public interface PaymentPayerResolver {

    /** Returns the OpenID issued by {@code appId} for this consumer, or null when absent. */
    String openid(Long consumerId, String appId);
}
