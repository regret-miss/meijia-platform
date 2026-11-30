package org.ruoyi.nail.reception.rag;

import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.store.embedding.EmbeddingStore;
import org.junit.jupiter.api.Test;

import java.util.Collection;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class KnowledgeIndexWorkerTest {

    @Test
    void shouldNotDeleteWhenNoVersionHasEverBeenIndexed() {
        @SuppressWarnings("unchecked")
        EmbeddingStore<TextSegment> store = mock(EmbeddingStore.class);

        KnowledgeIndexWorker.removeVersions(store, "000000", 42L, null, null);

        verify(store, never()).removeAll(org.mockito.ArgumentMatchers.<Collection<String>>any());
    }

    @Test
    void shouldDeleteDistinctDeterministicVersionIds() {
        @SuppressWarnings("unchecked")
        EmbeddingStore<TextSegment> store = mock(EmbeddingStore.class);

        KnowledgeIndexWorker.removeVersions(store, "000000", 42L, 1, 2, 2, 0, null);

        verify(store).removeAll(java.util.List.of(
            "nail-kb-000000-42-v1",
            "nail-kb-000000-42-v2"
        ));
    }
}
