package org.ruoyi.nail.reception.document;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("dev")
class KnowledgeDocumentChunkerTest {
    private final KnowledgeDocumentChunker chunker = new KnowledgeDocumentChunker();

    @Test
    void keepsShortStructuredDocumentAsSingleChunk() {
        List<String> chunks = chunker.split("营业时间\n\n周一至周五 10:00-20:00。\n\n节假日请提前预约。");

        assertEquals(1, chunks.size());
        assertTrue(chunks.get(0).contains("节假日请提前预约"));
    }

    @Test
    void splitsLongDocumentIntoBoundedOverlappingChunks() {
        String content = IntStream.range(0, 2200)
            .mapToObj(index -> "美甲知识段落" + index + "，用于验证结构化分块。")
            .reduce((left, right) -> left + "\n\n" + right).orElseThrow();

        List<String> chunks = chunker.split(content);

        assertTrue(chunks.size() > 1);
        assertTrue(chunks.size() <= KnowledgeDocumentChunker.MAX_CHUNKS);
        assertTrue(chunks.stream().allMatch(chunk -> !chunk.isBlank()));
    }
}
