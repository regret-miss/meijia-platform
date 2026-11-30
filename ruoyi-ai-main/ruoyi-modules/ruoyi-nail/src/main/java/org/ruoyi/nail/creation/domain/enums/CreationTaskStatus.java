package org.ruoyi.nail.creation.domain.enums;

public enum CreationTaskStatus {
    QUEUED,
    RUNNING,
    SUCCEEDED,
    PARTIAL_SUCCEEDED,
    FAILED,
    CANCELLED;

    public boolean canTransitionTo(CreationTaskStatus target) {
        return switch (this) {
            case QUEUED -> target == RUNNING || target == CANCELLED;
            case RUNNING -> target == SUCCEEDED || target == PARTIAL_SUCCEEDED || target == FAILED;
            default -> false;
        };
    }

    public boolean isTerminal() {
        return this != QUEUED && this != RUNNING;
    }
}
