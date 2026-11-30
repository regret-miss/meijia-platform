package org.ruoyi.nail.reception.rag;

import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingSearchRequest;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.filter.MetadataFilterBuilder;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;

@Component
public class LangChainTenantVectorSearch implements TenantVectorSearch {
    private final ObjectProvider<EmbeddingModel> embeddingModelProvider;
    private final ObjectProvider<EmbeddingStore<TextSegment>> embeddingStoreProvider;

    public LangChainTenantVectorSearch(
        @Qualifier("nailReceptionEmbeddingModel") ObjectProvider<EmbeddingModel> embeddingModelProvider,
        @Qualifier("nailReceptionEmbeddingStore") ObjectProvider<EmbeddingStore<TextSegment>> embeddingStoreProvider) {
        this.embeddingModelProvider = embeddingModelProvider;
        this.embeddingStoreProvider = embeddingStoreProvider;
    }

    @Override
    public List<VectorCandidate> search(String tenantId, String query, int topK, double minScore) {
        EmbeddingModel model = embeddingModelProvider.getIfAvailable();
        if (model == null) {
            return List.of();
        }
        float[] vector;
        try {
            vector = model.embed(query).content().vector();
        } catch (RuntimeException unavailable) {
            return List.of();
        }
        return searchWithVector(tenantId, query, topK, minScore, vector);
    }

    @Override
    public List<VectorCandidate> searchWithVector(String tenantId, String query, int topK,
                                                  double minScore, float[] queryVector) {
        if (queryVector == null) {
            return search(tenantId, query, topK, minScore);
        }
        try {
            EmbeddingStore<TextSegment> store = embeddingStoreProvider.getIfAvailable();
            if (store == null) {
                return List.of();
            }
            EmbeddingSearchRequest request = EmbeddingSearchRequest.builder()
                .queryEmbedding(Embedding.from(queryVector))
                .maxResults(topK)
                .minScore(minScore)
                .filter(MetadataFilterBuilder.metadataKey("tenant_id").isEqualTo(tenantId))
                .build();
            return store.search(request).matches().stream()
                .filter(match -> match.embedded() != null)
                .filter(match -> tenantId.equals(match.embedded().metadata().getString("tenant_id")))
                .map(match -> toCandidate(match.embedded(), match.score()))
                .filter(Objects::nonNull)
                .toList();
        } catch (RuntimeException unavailable) {
            return List.of();
        }
    }

    private static VectorCandidate toCandidate(TextSegment segment, Double score) {
        Long entryId = segment.metadata().getLong("entry_id");
        Integer version = segment.metadata().getInteger("version");
        if (entryId == null || version == null || score == null) {
            return null;
        }
        return new VectorCandidate(entryId, version, score);
    }
}
