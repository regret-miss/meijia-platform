package org.ruoyi.nail.reception.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;
import org.ruoyi.nail.reception.mapper.NailKnowledgeEntryMapper;
import redis.clients.jedis.UnifiedJedis;
import redis.clients.jedis.exceptions.JedisDataException;
import redis.clients.jedis.search.schemafields.SchemaField;
import redis.clients.jedis.search.schemafields.TagField;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("dev")
class ReceptionRagConfigurationTest {

    @Test
    void readsVectorDimensionFromRedisSearchInfo() {
        Map<String, Object> info = Map.of("attributes", List.of(
            List.of("identifier", "$.text", "attribute", "text", "type", "TEXT"),
            List.of("identifier", "$.vector", "attribute", "vector", "type", "VECTOR",
                "algorithm", "HNSW", "data_type", "FLOAT32", "dim", 1024L)
        ));

        assertEquals(1024, ReceptionRagConfiguration.vectorDimension(info));
    }

    @Test
    void metadataConfigUsesTagNameAsAlias() {
        Map<String, SchemaField> config = ReceptionRagConfiguration.metadataConfig();

        assertEquals(4, config.size());
        for (Map.Entry<String, SchemaField> entry : config.entrySet()) {
            TagField field = (TagField) entry.getValue();
            // 过滤语法 @key:{value} 依赖属性别名为元数据 key 名
            assertEquals(entry.getKey(), field.getFieldName().getAttribute());
        }
    }

    @Test
    void incompatibleIndexIsDroppedAndEntriesAreQueuedForReindex() {
        UnifiedJedis jedis = mock(UnifiedJedis.class);
        NailKnowledgeEntryMapper entryMapper = mock(NailKnowledgeEntryMapper.class);
        ReceptionProperties.Redis redis = redisProperties();
        when(jedis.ftInfo("nail_kb_idx")).thenReturn(indexInfo(2048L, true));

        ReceptionRagConfiguration.ensureCompatibleIndex(jedis, redis, entryMapper);

        verify(entryMapper).resetAllForReindex(any());
        verify(jedis).ftDropIndexDD("nail_kb_idx");
    }

    @Test
    void wrongMetadataFieldTypeIsDroppedWithoutPurgingDocuments() {
        UnifiedJedis jedis = mock(UnifiedJedis.class);
        NailKnowledgeEntryMapper entryMapper = mock(NailKnowledgeEntryMapper.class);
        ReceptionProperties.Redis redis = redisProperties();
        // 维度匹配，但 tenant_id 被建成了 TEXT（属性别名缺失的典型症状）
        when(jedis.ftInfo("nail_kb_idx")).thenReturn(indexInfo(1024L, false));

        ReceptionRagConfiguration.ensureCompatibleIndex(jedis, redis, entryMapper);

        verify(entryMapper, never()).resetAllForReindex(any());
        verify(jedis).ftDropIndex("nail_kb_idx");
        verify(jedis, never()).ftDropIndexDD(any());
    }

    @Test
    void compatibleIndexIsKept() {
        UnifiedJedis jedis = mock(UnifiedJedis.class);
        NailKnowledgeEntryMapper entryMapper = mock(NailKnowledgeEntryMapper.class);
        ReceptionProperties.Redis redis = redisProperties();
        when(jedis.ftInfo("nail_kb_idx")).thenReturn(indexInfo(1024L, true));

        ReceptionRagConfiguration.ensureCompatibleIndex(jedis, redis, entryMapper);

        verify(entryMapper, never()).resetAllForReindex(any());
        verify(jedis, never()).ftDropIndex(any());
        verify(jedis, never()).ftDropIndexDD(any());
    }

    @Test
    void missingIndexIsLeftForEmbeddingStoreToCreate() {
        UnifiedJedis jedis = mock(UnifiedJedis.class);
        NailKnowledgeEntryMapper entryMapper = mock(NailKnowledgeEntryMapper.class);
        ReceptionProperties.Redis redis = redisProperties();
        when(jedis.ftInfo("nail_kb_idx")).thenThrow(new JedisDataException("Unknown Index name"));

        ReceptionRagConfiguration.ensureCompatibleIndex(jedis, redis, entryMapper);

        verify(entryMapper, never()).resetAllForReindex(any());
        verify(jedis, never()).ftDropIndexDD(any());
    }

    /**
     * @param tagMetadata true 时元数据字段为 TAG 且带 key 别名；false 时 tenant_id 为 TEXT 且别名缺失
     */
    private static Map<String, Object> indexInfo(Long dimension, boolean tagMetadata) {
        List<Object> attributes = new ArrayList<>();
        attributes.add(List.of("identifier", "$.text", "attribute", "text", "type", "TEXT"));
        attributes.add(List.of("identifier", "$.vector", "attribute", "vector", "type", "VECTOR",
            "algorithm", "HNSW", "data_type", "FLOAT32", "dim", dimension));
        for (String key : List.of("tenant_id", "entry_id", "version", "embedding_model")) {
            if (tagMetadata) {
                attributes.add(List.of("identifier", "$." + key, "attribute", key, "type", "TAG",
                    "SEPARATOR", "|"));
            } else if ("tenant_id".equals(key)) {
                attributes.add(List.of("identifier", "$." + key, "attribute", "$." + key,
                    "type", "TEXT"));
            }
        }
        return Map.of("attributes", attributes);
    }

    private static ReceptionProperties.Redis redisProperties() {
        ReceptionProperties.Redis redis = new ReceptionProperties.Redis();
        redis.setIndexName("nail_kb_idx");
        redis.setDimension(1024);
        return redis;
    }
}
