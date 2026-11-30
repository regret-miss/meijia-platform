package org.ruoyi.nail.consumer.domain;

/** Constructed by trusted verification adapters, never deserialized from an HTTP body. */
public record VerifiedIdentity(Type type, String appId, String externalId) {
    public enum Type { PHONE, WECHAT_OPENID, WECHAT_UNIONID }
    public VerifiedIdentity {
        if (type == null || appId == null || externalId == null || externalId.isBlank()) {
            throw new IllegalArgumentException("Incomplete verified identity");
        }
    }

    @Override public String toString() { return "VerifiedIdentity[type=" + type + "]"; }
}
