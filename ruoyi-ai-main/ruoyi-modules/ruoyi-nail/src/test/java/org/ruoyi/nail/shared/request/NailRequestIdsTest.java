package org.ruoyi.nail.shared.request;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Tag("dev")
class NailRequestIdsTest {

    @Test
    void acceptsDocumentedFormat() {
        assertEquals("req_20260831_0001", NailRequestIds.requireValid("req_20260831_0001"));
    }

    @Test
    void rejectsShortOrUnsafeValues() {
        NailBusinessException exception = assertThrows(NailBusinessException.class,
            () -> NailRequestIds.requireValid("../unsafe"));
        assertEquals(NailErrorCode.REQUEST_ID_INVALID, exception.getErrorCode());
    }
}
