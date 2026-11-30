package org.ruoyi.nail.reception.channel;

public record CallbackVerification(boolean verified, String tenantId, String reason) {
    public static CallbackVerification accepted(String tenantId) {
        return new CallbackVerification(true, tenantId, "");
    }

    public static CallbackVerification rejected(String reason) {
        return new CallbackVerification(false, "", reason);
    }
}

