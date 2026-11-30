package org.ruoyi.nail.reception.dto;

public record WebhookAck(boolean accepted, int newMessages, int duplicateMessages) {
}

