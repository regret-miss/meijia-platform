package org.ruoyi.nail.reception.rag;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.langchain4j.model.embedding.EmbeddingModel;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.service.ReceptionHashes;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * {@link KnowledgeEvidenceCache} 的 Redis 实现（精确 + 语义两级）。
 *
 * <p><strong>精确级</strong>：key = 租户 + 归一化问题哈希，与旧实现一致；</p>
 *
 * <p><strong>语义级</strong>：精确未命中时把问题 embedding 后，与租户缓存桶
 * （每租户一个 Redis hash）里的历史问题向量做余弦相似度比对，达到
 * {@code rag-cache-min-score} 即命中——重复提问换种说法也能吃到缓存。
 * 桶按 {@code rag-cache-max-entries} 有界，超限按最旧淘汰；向量以 float32
 * 字节数组 base64 存储，避免 JSON 数字数组的体积膨胀。语义级只在此处做一次
 * embedding 调用，缺失/失败一律按未命中降级，缓存永不拖垮检索。</p>
 */
@Slf4j
@Component
public class RedisKnowledgeEvidenceCache implements KnowledgeEvidenceCache {

    private static final String KEY_PREFIX = "nail:reception:rag-cache:";
    private static final String HASH_PREFIX = "nail:reception:qcache:";

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final ReceptionProperties properties;
    private final ObjectProvider<EmbeddingModel> embeddingModelProvider;

    public RedisKnowledgeEvidenceCache(StringRedisTemplate redisTemplate,
                                       ObjectMapper objectMapper,
                                       ReceptionProperties properties,
                                       @Qualifier("nailReceptionEmbeddingModel")
                                       ObjectProvider<EmbeddingModel> embeddingModelProvider) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.properties = properties;
        this.embeddingModelProvider = embeddingModelProvider;
    }

    @Override
    public List<KnowledgeEvidence> get(String tenantId, String normalizedQuestion) {
        return get(tenantId, normalizedQuestion, null);
    }

    @Override
    public List<KnowledgeEvidence> get(String tenantId, String normalizedQuestion, float[] queryVector) {
        if (!available()) {
            return null;
        }
        List<KnowledgeEvidence> exact = readKey(key(tenantId, normalizedQuestion));
        if (exact != null) {
            return exact;
        }
        return semanticGet(tenantId, normalizedQuestion, queryVector);
    }

    @Override
    public void put(String tenantId, String normalizedQuestion, List<KnowledgeEvidence> evidence) {
        put(tenantId, normalizedQuestion, evidence, null);
    }

    @Override
    public void put(String tenantId, String normalizedQuestion, List<KnowledgeEvidence> evidence,
                    float[] queryVector) {
        if (!available() || evidence == null || evidence.isEmpty()) {
            return;
        }
        writeKey(key(tenantId, normalizedQuestion), evidence);
        semanticPut(tenantId, normalizedQuestion, evidence, queryVector);
    }

    @Override
    public void invalidate(String tenantId) {
        if (!available()) {
            return;
        }
        try {
            Set<String> keys = redisTemplate.keys(KEY_PREFIX + tenantId + ":*");
            if (keys != null && !keys.isEmpty()) {
                redisTemplate.delete(keys);
            }
            redisTemplate.delete(hashKey(tenantId));
        } catch (RuntimeException failure) {
            log.warn("RAG evidence cache invalidate failed, tenantId={}, type={}",
                tenantId, failure.getClass().getSimpleName());
        }
    }

    // ===== 精确级 =====

    private List<KnowledgeEvidence> readKey(String key) {
        try {
            String json = redisTemplate.opsForValue().get(key);
            return decode(json);
        } catch (RuntimeException failure) {
            log.warn("RAG evidence cache read failed, key={}, type={}", key, failure.getClass().getSimpleName());
            return null;
        }
    }

    private void writeKey(String key, List<KnowledgeEvidence> evidence) {
        try {
            redisTemplate.opsForValue().set(key, objectMapper.writeValueAsString(evidence),
                properties.getRagCacheTtl());
        } catch (RuntimeException | IOException failure) {
            log.warn("RAG evidence cache write failed, key={}, type={}", key, failure.getClass().getSimpleName());
        }
    }

    private List<KnowledgeEvidence> decode(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<KnowledgeEvidence>>() {
            });
        } catch (IOException failure) {
            log.warn("RAG evidence cache decode failed, type={}", failure.getClass().getSimpleName());
            return null;
        }
    }

    // ===== 语义级 =====

    private List<KnowledgeEvidence> semanticGet(String tenantId, String normalizedQuestion,
                                               float[] queryVector) {
        if (!properties.isRagCacheSemanticEnabled()) {
            return null;
        }
        try {
            float[] query = queryVector != null ? queryVector : embed(normalizedQuestion);
            if (query == null) {
                return null;
            }
            Map<Object, Object> entries = redisTemplate.opsForHash().entries(hashKey(tenantId));
            if (entries == null || entries.isEmpty()) {
                return null;
            }
            String best = null;
            double bestScore = -1D;
            for (Object value : entries.values()) {
                if (!(value instanceof String raw) || raw.isBlank()) {
                    continue;
                }
                JsonNode node = objectMapper.readTree(raw);
                float[] vector = decodeVector(node);
                if (vector == null || vector.length != query.length) {
                    continue;
                }
                double score = cosine(query, vector);
                if (score > bestScore) {
                    bestScore = score;
                    best = node.path("e").toString();
                }
            }
            if (best == null || bestScore < properties.getRagCacheMinScore()) {
                return null;
            }
            return objectMapper.readValue(best, new TypeReference<List<KnowledgeEvidence>>() {
            });
        } catch (RuntimeException | IOException failure) {
            log.warn("RAG semantic cache lookup failed, tenantId={}, type={}",
                tenantId, failure.getClass().getSimpleName());
            return null;
        }
    }

    private void semanticPut(String tenantId, String normalizedQuestion, List<KnowledgeEvidence> evidence,
                             float[] queryVector) {
        if (!properties.isRagCacheSemanticEnabled()) {
            return;
        }
        try {
            float[] vector = queryVector != null ? queryVector : embed(normalizedQuestion);
            if (vector == null) {
                return;
            }
            ObjectNode payload = objectMapper.createObjectNode();
            payload.put("v", Base64.getEncoder().encodeToString(toBytes(vector)));
            payload.put("ts", System.currentTimeMillis());
            payload.set("e", objectMapper.valueToTree(evidence));
            String hashKey = hashKey(tenantId);
            redisTemplate.opsForHash().put(hashKey, ReceptionHashes.sha256(normalize(normalizedQuestion)),
                objectMapper.writeValueAsString(payload));
            evictIfNeeded(tenantId, hashKey);
        } catch (RuntimeException | IOException failure) {
            log.warn("RAG semantic cache write failed, tenantId={}, type={}",
                tenantId, failure.getClass().getSimpleName());
        }
    }

    /** 桶超限时淘汰最旧一条：只在写入时惰性执行，控制规模而不是严格 LRU。 */
    private void evictIfNeeded(String tenantId, String hashKey) {
        Long size = redisTemplate.opsForHash().size(hashKey);
        if (size == null || size <= properties.getRagCacheMaxEntries()) {
            return;
        }
        Map<Object, Object> entries = redisTemplate.opsForHash().entries(hashKey);
        if (entries == null || entries.isEmpty()) {
            return;
        }
        String oldestField = null;
        long oldestTs = Long.MAX_VALUE;
        for (Map.Entry<Object, Object> entry : entries.entrySet()) {
            try {
                long ts = objectMapper.readTree(entry.getValue().toString()).path("ts").asLong(0L);
                if (ts < oldestTs) {
                    oldestTs = ts;
                    oldestField = String.valueOf(entry.getKey());
                }
            } catch (IOException ignored) {
                // 脏条目不参与淘汰决策
            }
        }
        if (oldestField != null) {
            redisTemplate.opsForHash().delete(hashKey, oldestField);
            log.debug("RAG semantic cache evicted oldest entry, tenantId={}", tenantId);
        }
    }

    private float[] embed(String text) {
        EmbeddingModel model = embeddingModelProvider == null ? null : embeddingModelProvider.getIfAvailable();
        if (model == null) {
            return null;
        }
        try {
            return model.embed(text).content().vector();
        } catch (RuntimeException failure) {
            log.warn("RAG semantic cache embedding failed, type={}", failure.getClass().getSimpleName());
            return null;
        }
    }

    private static float[] decodeVector(JsonNode node) {
        try {
            byte[] bytes = Base64.getDecoder().decode(node.path("v").asText(""));
            ByteBuffer buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN);
            float[] vector = new float[bytes.length / Float.BYTES];
            for (int i = 0; i < vector.length; i++) {
                vector[i] = buffer.getFloat();
            }
            return vector;
        } catch (RuntimeException failure) {
            return null;
        }
    }

    private static byte[] toBytes(float[] vector) {
        ByteBuffer buffer = ByteBuffer.allocate(vector.length * Float.BYTES).order(ByteOrder.BIG_ENDIAN);
        for (float value : vector) {
            buffer.putFloat(value);
        }
        return buffer.array();
    }

    private static double cosine(float[] left, float[] right) {
        double dot = 0D;
        double leftNorm = 0D;
        double rightNorm = 0D;
        for (int i = 0; i < left.length; i++) {
            dot += (double) left[i] * right[i];
            leftNorm += (double) left[i] * left[i];
            rightNorm += (double) right[i] * right[i];
        }
        if (leftNorm <= 0D || rightNorm <= 0D) {
            return 0D;
        }
        return dot / (Math.sqrt(leftNorm) * Math.sqrt(rightNorm));
    }

    private boolean available() {
        return properties.isRagCacheEnabled() && properties.getRedis().isEnabled();
    }

    private static String key(String tenantId, String normalizedQuestion) {
        return KEY_PREFIX + tenantId + ":"
            + ReceptionHashes.sha256(normalize(normalizedQuestion));
    }

    private static String hashKey(String tenantId) {
        return HASH_PREFIX + tenantId;
    }

    private static String normalize(String question) {
        return question == null ? "" : question.trim().toLowerCase(Locale.ROOT);
    }
}