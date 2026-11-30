package org.ruoyi.nail.creation.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;
import org.ruoyi.nail.creation.domain.enums.CreationTaskType;
import org.ruoyi.nail.creation.domain.enums.CreativeMode;
import org.ruoyi.nail.creation.dto.CreateCreationTaskRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

@Tag("dev")
class CreationRequestHasherTest {

    @Test
    void hashIsStableAfterControlCharacterNormalization() {
        CreateCreationTaskRequest left = request();
        CreateCreationTaskRequest right = request();
        left.setPrompt("  法式\u0000渐变  ");
        right.setPrompt("法式渐变");

        assertEquals(CreationRequestHasher.hash(left), CreationRequestHasher.hash(right));
    }

    @Test
    void hashChangesWhenBusinessInputChanges() {
        CreateCreationTaskRequest left = request();
        CreateCreationTaskRequest right = request();
        right.setOutputCount(2);

        assertNotEquals(CreationRequestHasher.hash(left), CreationRequestHasher.hash(right));
    }

    private static CreateCreationTaskRequest request() {
        CreateCreationTaskRequest request = new CreateCreationTaskRequest();
        request.setTaskType(CreationTaskType.TEXT_TO_IMAGE);
        request.setPrompt("法式渐变");
        request.setTitle("春日款");
        request.setAspectRatio("1:1");
        request.setResolution("2K");
        request.setOutputCount(1);
        request.setCreativeMode(CreativeMode.DESIGN_BOARD);
        return request;
    }
}
