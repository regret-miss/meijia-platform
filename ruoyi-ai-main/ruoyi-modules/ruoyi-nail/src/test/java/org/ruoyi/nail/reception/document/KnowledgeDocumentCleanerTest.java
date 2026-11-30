package org.ruoyi.nail.reception.document;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

@Tag("dev")
class KnowledgeDocumentCleanerTest {
    private final KnowledgeDocumentCleaner cleaner = new KnowledgeDocumentCleaner();

    @Test
    void normalizesWhitespaceControlsAndParagraphsWithoutRewritingContent() {
        String raw = "  第一段\r\n\t继续第一段\u0000\r\n\r\n\r\n  第二段\u00A0内容  ";

        assertEquals("第一段\n继续第一段\n\n第二段 内容", cleaner.clean(raw));
    }

    @Test
    void blankInputProducesNoKnowledge() {
        assertEquals("", cleaner.clean(" \r\n\t "));
    }
}
