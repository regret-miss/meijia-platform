package org.ruoyi.nail.reception.rag;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class RedisKnowledgeEvidenceCacheTest {

    private static final String TENANT = "tenant-a";
    private static final float[] QUERY_VECTOR = new float[]{1f, 0f, 0f};

    @Mock private StringRedisTemplate redisTemplate;
    @Mock private ValueOperations<String, String> valueOps;
    @Mock private HashOperations<String, Object, Object> hashOps;
    @Mock private ObjectProvider<EmbeddingModel> embeddingModelProvider;

    private ObjectMapper objectMapper = new ObjectMapper();
    private ReceptionProperties properties;
    private RedisKnowledgeEvidenceCache cache;

    @BeforeEach
    void setUp() {
        properties = new ReceptionProperties();
        properties.getRedis().setEnabled(true);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        cache = new RedisKnowledgeEvidenceCache(redisTemplate, objectMapper, properties,
            embeddingModelProvider);
    }

    private void mockHashOps() {
        when(redisTemplate.opsForHash()).thenReturn(hashOps);
    }

    @Test
    void exactHitSkipsSemanticLookupAndEmbedding() {
        KnowledgeEvidence evidence = new KnowledgeEvidence(7L, 1, "纯色甲", "纯色甲88元", "STYLE", 0.9D);
        when(valueOps.get(anyString())).thenReturn(writeJson(List.of(evidence)));

        List<KnowledgeEvidence> result = cache.get(TENANT, "纯色甲价格");

        assertEquals(List.of(7L), result.stream().map(KnowledgeEvidence::entryId).toList());
        verify(embeddingModelProvider, never()).getIfAvailable();
    }

    @Test
    void semanticHitReturnsEvidenceForParaphrasedQuestion() {
        mockHashOps();
        EmbeddingModel model = mock(EmbeddingModel.class);
        when(model.embed(anyString())).thenReturn(Response.from(Embedding.from(QUERY_VECTOR)));
        when(embeddingModelProvider.getIfAvailable()).thenReturn(model);
        when(valueOps.get(anyString())).thenReturn(null);
        KnowledgeEvidence evidence = new KnowledgeEvidence(9L, 1, "法式甲", "法式甲128元", "STYLE", 0.95D);
        String payload = "{\"v\":\"" + vectorBase64(QUERY_VECTOR) + "\",\"ts\":1,\"e\":"
            + writeJson(List.of(evidence)) + "}";
        when(hashOps.entries(anyString())).thenReturn(Map.of("f-1", payload));

        List<KnowledgeEvidence> result = cache.get(TENANT, "法式美甲什么价位");

        assertEquals(List.of(9L), result.stream().map(KnowledgeEvidence::entryId).toList());
    }

    @Test
    void semanticMissBelowThresholdFallsThroughToNil() {
        mockHashOps();
        EmbeddingModel model = mock(EmbeddingModel.class);
        when(model.embed(anyString())).thenReturn(Response.from(Embedding.from(QUERY_VECTOR)));
        when(embeddingModelProvider.getIfAvailable()).thenReturn(model);
        when(valueOps.get(anyString())).thenReturn(null);
        String payload = "{\"v\":\"" + vectorBase64(new float[]{0f, 1f, 0f}) + "\",\"ts\":1,\"e\":\"[]\"}";
        when(hashOps.entries(anyString())).thenReturn(Map.of("f-1", payload));

        assertNull(cache.get(TENANT, "法式美甲什么价位"));
    }

    @Test
    void putWritesExactKeyAndSemanticBucket() {
        mockHashOps();
        EmbeddingModel model = mock(EmbeddingModel.class);
        when(model.embed(anyString())).thenReturn(Response.from(Embedding.from(QUERY_VECTOR)));
        when(embeddingModelProvider.getIfAvailable()).thenReturn(model);
        when(hashOps.size(anyString())).thenReturn(0L);
        KnowledgeEvidence evidence = new KnowledgeEvidence(11L, 1, "猫眼甲", "猫眼胶88元", "STYLE", 0.9D);

        cache.put(TENANT, "猫眼甲多少钱", List.of(evidence));

        verify(valueOps).set(anyString(), anyString(), eq(properties.getRagCacheTtl()));
        verify(hashOps).put(anyString(), anyString(), anyString());
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static String vectorBase64(float[] vector) {
        java.nio.ByteBuffer buffer = java.nio.ByteBuffer.allocate(vector.length * Float.BYTES)
            .order(java.nio.ByteOrder.BIG_ENDIAN);
        for (float v : vector) {
            buffer.putFloat(v);
        }
        return Base64.getEncoder().encodeToString(buffer.array());
    }
}