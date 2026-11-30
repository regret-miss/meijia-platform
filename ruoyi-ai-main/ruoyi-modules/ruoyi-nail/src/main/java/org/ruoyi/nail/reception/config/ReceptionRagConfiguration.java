package org.ruoyi.nail.reception.config;

import dev.langchain4j.community.store.embedding.redis.RedisEmbeddingStore;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingStore;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.factory.EmbeddingModelFactory;
import org.ruoyi.nail.reception.mapper.NailKnowledgeEntryMapper;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import redis.clients.jedis.UnifiedJedis;
import redis.clients.jedis.exceptions.JedisDataException;
import redis.clients.jedis.search.schemafields.SchemaField;
import redis.clients.jedis.search.schemafields.TagField;

import java.net.URI;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Configuration
@ConditionalOnProperty(prefix = "nail.reception.redis", name = "enabled", havingValue = "true")
public class ReceptionRagConfiguration {

    @Bean(name = "nailReceptionEmbeddingModel")
    public EmbeddingModel nailReceptionEmbeddingModel(EmbeddingModelFactory factory,
                                                        ReceptionProperties properties) {
        String modelName = properties.getEmbeddingModel();
        if (modelName == null || modelName.isBlank()) {
            throw new IllegalStateException("nail.reception.embedding-model is required when Redis RAG is enabled");
        }
        return factory.createModel(modelName);
    }

    @Bean(name = "nailReceptionJedis", destroyMethod = "close")
    public UnifiedJedis nailReceptionJedis(ReceptionProperties properties) {
        return new UnifiedJedis(URI.create(properties.getRedis().getUrl()));
    }

    @Bean(name = "nailReceptionEmbeddingStore")
    public EmbeddingStore<TextSegment> nailReceptionEmbeddingStore(
        @Qualifier("nailReceptionJedis") UnifiedJedis jedis,
        ReceptionProperties properties,
        NailKnowledgeEntryMapper entryMapper) {
        ReceptionProperties.Redis redis = properties.getRedis();
        ensureCompatibleIndex(jedis, redis, entryMapper);
        return RedisEmbeddingStore.builder()
            .unifiedJedis(jedis)
            .indexName(redis.getIndexName())
            .prefix(redis.getPrefix())
            .dimension(redis.getDimension())
            .metadataConfig(metadataConfig())
            .build();
    }

    /**
     * langchain4j 的过滤语法使用元数据 key 名（如 {@code @tenant_id:{...}}），
     * 因此索引属性必须以 key 名作为别名（AS），否则 TAG 过滤永远匹配不到。
     */
    static Map<String, SchemaField> metadataConfig() {
        Map<String, SchemaField> config = new LinkedHashMap<>();
        for (String key : List.of("tenant_id", "entry_id", "version", "embedding_model")) {
            config.put(key, TagField.of("$." + key).as(key).separator('|'));
        }
        return config;
    }

    static void ensureCompatibleIndex(UnifiedJedis jedis, ReceptionProperties.Redis redis,
                                      NailKnowledgeEntryMapper entryMapper) {
        Map<String, Object> info;
        try {
            info = jedis.ftInfo(redis.getIndexName());
        } catch (JedisDataException missing) {
            if (isMissingIndex(missing)) {
                return;
            }
            throw missing;
        }
        Integer actualDimension = vectorDimension(info);
        if (actualDimension == null) {
            throw new IllegalStateException("Unable to determine vector dimension for Redis index "
                + redis.getIndexName());
        }
        boolean metadataCompatible = metadataFieldsCompatible(info);
        if (actualDimension == redis.getDimension() && metadataCompatible) {
            return;
        }

        if (metadataCompatible) {
            int resetEntries = entryMapper.resetAllForReindex(new Date());
            jedis.ftDropIndexDD(redis.getIndexName());
            log.warn("Rebuilding incompatible nail knowledge index, index={}, oldDimension={}, newDimension={}, "
                    + "entriesQueued={}", redis.getIndexName(), actualDimension, redis.getDimension(), resetEntries);
        } else {
            // 仅字段定义不兼容：JSON 文档本身有效，保留数据，重建索引后由 Redis 自动回填
            jedis.ftDropIndex(redis.getIndexName());
            log.warn("Rebuilding nail knowledge index with corrected field definitions, index={}, "
                + "dimension={}", redis.getIndexName(), actualDimension);
        }
    }

    private static boolean metadataFieldsCompatible(Map<String, Object> info) {
        Object rawAttributes = info.get("attributes");
        if (!(rawAttributes instanceof List<?> attributes)) {
            return false;
        }
        for (String key : List.of("tenant_id", "entry_id", "version", "embedding_model")) {
            boolean found = false;
            for (Object rawAttribute : attributes) {
                if (!(rawAttribute instanceof List<?> attribute)) {
                    continue;
                }
                Map<String, String> flat = flatAttribute(attribute);
                if (!key.equals(flat.get("attribute"))) {
                    continue;
                }
                if (!"TAG".equalsIgnoreCase(flat.get("type"))) {
                    return false;
                }
                found = true;
                break;
            }
            if (!found) {
                return false;
            }
        }
        return true;
    }

    private static Map<String, String> flatAttribute(List<?> attribute) {
        Map<String, String> flat = new LinkedHashMap<>();
        for (int index = 0; index + 1 < attribute.size(); index += 2) {
            flat.put(String.valueOf(attribute.get(index)), String.valueOf(attribute.get(index + 1)));
        }
        return flat;
    }

    static Integer vectorDimension(Map<String, Object> info) {
        Object rawAttributes = info.get("attributes");
        if (!(rawAttributes instanceof List<?> attributes)) {
            return null;
        }
        for (Object rawAttribute : attributes) {
            if (!(rawAttribute instanceof List<?> attribute) || !isVectorAttribute(attribute)) {
                continue;
            }
            for (int index = 0; index + 1 < attribute.size(); index += 2) {
                if ("dim".equalsIgnoreCase(String.valueOf(attribute.get(index)))) {
                    Object value = attribute.get(index + 1);
                    if (value instanceof Number number) {
                        return number.intValue();
                    }
                    try {
                        return Integer.valueOf(String.valueOf(value));
                    } catch (NumberFormatException invalid) {
                        return null;
                    }
                }
            }
        }
        return null;
    }

    private static boolean isVectorAttribute(List<?> attribute) {
        for (int index = 0; index + 1 < attribute.size(); index += 2) {
            String key = String.valueOf(attribute.get(index));
            String value = String.valueOf(attribute.get(index + 1));
            if (("attribute".equalsIgnoreCase(key) && "vector".equalsIgnoreCase(value))
                || ("identifier".equalsIgnoreCase(key) && "$.vector".equalsIgnoreCase(value))) {
                return true;
            }
        }
        return false;
    }

    private static boolean isMissingIndex(JedisDataException failure) {
        String message = failure.getMessage();
        return message != null && (message.toLowerCase().contains("no such index")
            || message.toLowerCase().contains("unknown index name")
            || message.contains("SEARCH_INDEX_NOT_FOUND"));
    }
}
