package org.ruoyi.nail.reception.domain;

import java.util.Set;

public final class ReceptionConversationStatus {
    public static final String AI_ACTIVE = "AI_ACTIVE";
    public static final String HANDOFF = "HANDOFF";
    public static final String MANUAL_ACTIVE = "MANUAL_ACTIVE";
    public static final String CLOSED = "CLOSED";

    private static final Set<String> AI_BLOCKED = Set.of(HANDOFF, MANUAL_ACTIVE, CLOSED);

    private ReceptionConversationStatus() {
    }

    public static boolean blocksAi(String status) {
        return AI_BLOCKED.contains(status);
    }
}
