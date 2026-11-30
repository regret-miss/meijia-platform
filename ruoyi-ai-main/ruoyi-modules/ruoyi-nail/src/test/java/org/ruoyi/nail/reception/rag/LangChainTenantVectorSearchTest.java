package org.ruoyi.nail.reception.rag;

import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;
import dev.langchain4j.store.embedding.EmbeddingMatch;
import dev.langchain4j.store.embedding.EmbeddingSearchRequest;
import dev.langchain4j.store.embedding.EmbeddingSearchResult;
import dev.langchain4j.store.embedding.EmbeddingStore;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("dev")
class LangChainTenantVectorSearchTest {

    @Test
    @SuppressWarnings("unchecked")
    void appliesTenantFilterInsideKnnAndRejectsForeignMetadataAfterSearch() {
        EmbeddingModel model = mock(EmbeddingModel.class);
        EmbeddingStore<TextSegment> store = mock(EmbeddingStore.class);
        ObjectProvider<EmbeddingModel> modelProvider = mock(ObjectProvider.class);
        ObjectProvider<EmbeddingStore<TextSegment>> storeProvider = mock(ObjectProvider.class);
        Embedding embedding = Embedding.from(new float[]{0.1F, 0.2F});
        TextSegment own = segment("tenant-a", 1L);
        TextSegment foreign = segment("tenant-b", 2L);
        AtomicReference<EmbeddingSearchRequest> captured = new AtomicReference<>();
        when(modelProvider.getIfAvailable()).thenReturn(model);
        when(storeProvider.getIfAvailable()).thenReturn(store);
        when(model.embed("猫眼甲")).thenReturn(Response.from(embedding));
        when(store.search(any(EmbeddingSearchRequest.class))).thenAnswer(invocation -> {
            captured.set(invocation.getArgument(0));
            return new EmbeddingSearchResult<>(List.of(
                new EmbeddingMatch<>(0.91D, "own", embedding, own),
                new EmbeddingMatch<>(0.99D, "foreign", embedding, foreign)));
        });
        LangChainTenantVectorSearch search = new LangChainTenantVectorSearch(modelProvider, storeProvider);

        List<VectorCandidate> result = search.search("tenant-a", "猫眼甲", 5, 0.65D);

        EmbeddingSearchRequest request = captured.get();
        assertEquals(5, request.maxResults());
        assertEquals(0.65D, request.minScore());
        assertTrue(request.filter().test(own.metadata()));
        assertFalse(request.filter().test(foreign.metadata()));
        assertEquals(1, result.size());
        assertEquals(1L, result.get(0).entryId());
    }

    private static TextSegment segment(String tenantId, Long entryId) {
        Metadata metadata = new Metadata().put("tenant_id", tenantId)
            .put("entry_id", String.valueOf(entryId)).put("version", "1");
        return TextSegment.from("knowledge", metadata);
    }
}
