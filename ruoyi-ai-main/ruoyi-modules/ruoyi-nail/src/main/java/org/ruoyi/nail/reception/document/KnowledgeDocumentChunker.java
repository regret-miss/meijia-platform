package org.ruoyi.nail.reception.document;

import dev.langchain4j.data.document.Document;
import dev.langchain4j.data.document.splitter.DocumentSplitters;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class KnowledgeDocumentChunker {
    static final int MAX_TOKENS = 800;
    static final int OVERLAP_TOKENS = 80;
    static final int MAX_CHUNKS = 500;

    public List<String> split(String content) {
        List<String> chunks = DocumentSplitters.recursive(MAX_TOKENS, OVERLAP_TOKENS)
            .split(Document.from(content)).stream()
            .map(segment -> segment.text().trim())
            .filter(text -> !text.isBlank())
            .toList();
        if (chunks.size() > MAX_CHUNKS) {
            throw new IllegalArgumentException("Document produces too many chunks");
        }
        return chunks;
    }
}
