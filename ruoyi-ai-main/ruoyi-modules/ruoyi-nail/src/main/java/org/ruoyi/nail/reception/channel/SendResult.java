package org.ruoyi.nail.reception.channel;

public record SendResult(boolean success, String externalMessageId, String failureReason) {
    public static SendResult sent(String externalMessageId) {
        return new SendResult(true, externalMessageId, "");
    }

    public static SendResult failed(String reason) {
        return new SendResult(false, "", reason);
    }
}

