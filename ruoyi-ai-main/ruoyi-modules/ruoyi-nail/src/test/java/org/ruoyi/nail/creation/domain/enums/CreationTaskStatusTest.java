package org.ruoyi.nail.creation.domain.enums;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("dev")
class CreationTaskStatusTest {

    @Test
    void allowsOnlyDocumentedTransitions() {
        assertTrue(CreationTaskStatus.QUEUED.canTransitionTo(CreationTaskStatus.RUNNING));
        assertTrue(CreationTaskStatus.QUEUED.canTransitionTo(CreationTaskStatus.CANCELLED));
        assertTrue(CreationTaskStatus.RUNNING.canTransitionTo(CreationTaskStatus.SUCCEEDED));
        assertTrue(CreationTaskStatus.RUNNING.canTransitionTo(CreationTaskStatus.PARTIAL_SUCCEEDED));
        assertTrue(CreationTaskStatus.RUNNING.canTransitionTo(CreationTaskStatus.FAILED));

        assertFalse(CreationTaskStatus.QUEUED.canTransitionTo(CreationTaskStatus.SUCCEEDED));
        assertFalse(CreationTaskStatus.FAILED.canTransitionTo(CreationTaskStatus.RUNNING));
        assertTrue(CreationTaskStatus.SUCCEEDED.isTerminal());
        assertFalse(CreationTaskStatus.RUNNING.isTerminal());
    }
}
