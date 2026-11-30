package org.ruoyi.nail.reception.rag;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import dev.langchain4j.model.embedding.EmbeddingModel;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.domain.NailKnowledgeEntry;
import org.ruoyi.nail.reception.mapper.NailKnowledgeEntryMapper;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Date;

@Slf4j
@Service
public class TenantKnowledgeRetriever {
    private static final Set<String> STOP_WORDS = Set.of(
        "请问", "你好", "您好", "你们", "我们", "我想", "想要", "帮我", "麻烦", "一下",
        "可以", "能否", "能不能", "怎么", "什么", "哪些", "哪个", "有没有", "有什么",
        "吗", "呢", "啊", "呀", "吧", "哦", "的", "了", "着", "过", "和", "与", "跟",
        "咨询", "了解", "问下", "问一下", "想问", "这里", "那里", "这边", "那边"
    );

    private final NailKnowledgeEntryMapper entryMapper;
    private final TenantVectorSearch vectorSearch;
    private final ReceptionProperties properties;
    private final KnowledgeEvidenceCache evidenceCache;
    private final ObjectProvider<EmbeddingModel> embeddingModelProvider;

    public TenantKnowledgeRetriever(
        NailKnowledgeEntryMapper entryMapper,
        TenantVectorSearch vectorSearch,
        ReceptionProperties properties,
        KnowledgeEvidenceCache evidenceCache,
        @Qualifier("nailReceptionEmbeddingModel") ObjectProvider<EmbeddingModel> embeddingModelProvider) {
        this.entryMapper = entryMapper;
        this.vectorSearch = vectorSearch;
        this.properties = properties;
        this.evidenceCache = evidenceCache;
        this.embeddingModelProvider = embeddingModelProvider;
    }

    /**
     * 按知识条目类型（如 ADDRESS / BUSINESS_HOURS）直接查询启用中的门店知识；
     * 若知识库未配置，自动回落读取 {@link ReceptionProperties} 中的门店地址/营业时间配置。
     */
    public List<KnowledgeEvidence> retrieveByEntryType(String tenantId, String entryType) {
        if (tenantId == null || entryType == null || entryType.isBlank()) {
            return List.of();
        }
        String normalizedType = entryType.trim().toUpperCase(Locale.ROOT);
        Date now = new Date();
        List<NailKnowledgeEntry> entries = entryMapper.selectList(Wrappers.<NailKnowledgeEntry>lambdaQuery()
            .eq(NailKnowledgeEntry::getTenantId, tenantId)
            .eq(NailKnowledgeEntry::getEntryType, normalizedType)
            .eq(NailKnowledgeEntry::getStatus, "ACTIVE")
            .eq(NailKnowledgeEntry::getDelFlag, "0")
            .and(item -> item.isNull(NailKnowledgeEntry::getEffectiveTime)
                .or().le(NailKnowledgeEntry::getEffectiveTime, now))
            .and(item -> item.isNull(NailKnowledgeEntry::getExpiresTime)
                .or().gt(NailKnowledgeEntry::getExpiresTime, now))
            .orderByDesc(NailKnowledgeEntry::getUpdateTime)
            .last("limit 3"));
        if (entries != null && !entries.isEmpty()) {
            return entries.stream()
                .map(entry -> new KnowledgeEvidence(entry.getId(), entry.getVersion(),
                    entry.getTitle(), entry.getContent(), entry.getEntryType(), 1.0D))
                .toList();
        }
        // 知识库未配置时，回落读取 ReceptionProperties 中的静态门店配置
        if ("ADDRESS".equals(normalizedType)
            && properties.getStoreAddress() != null && !properties.getStoreAddress().isBlank()) {
            return List.of(new KnowledgeEvidence(-1L, 1, "门店地址",
                properties.getStoreAddress().trim(), "ADDRESS", 1.0D));
        }
        if ("BUSINESS_HOURS".equals(normalizedType)
            && properties.getBusinessHours() != null && !properties.getBusinessHours().isBlank()) {
            return List.of(new KnowledgeEvidence(-2L, 1, "营业时间",
                properties.getBusinessHours().trim(), "BUSINESS_HOURS", 1.0D));
        }
        return List.of();
    }

    public List<KnowledgeEvidence> retrieve(String tenantId, String question) {
        // 语义缓存：相同/近似问题命中时跳过 embedding + KNN + DB 查询；知识变更由治理链路主动失效
        String normalized = question == null ? "" : question.trim().toLowerCase(Locale.ROOT);
        if (evidenceCache != null) {
            List<KnowledgeEvidence> cached = evidenceCache.get(tenantId, normalized);
            if (cached != null) {
                return cached;
            }
        }
        // 一次 embedding 共享给语义缓存与向量检索，避免远程模型下同一问题被编码两次
        float[] queryVector = embedOnce(normalized);
        if (evidenceCache != null) {
            List<KnowledgeEvidence> semantic = evidenceCache.get(tenantId, normalized, queryVector);
            if (semantic != null) {
                return semantic;
            }
        }
        List<KnowledgeEvidence> evidence = doRetrieve(tenantId, question, queryVector);
        if (evidenceCache != null && !evidence.isEmpty()) {
            evidenceCache.put(tenantId, normalized, evidence, queryVector);
        }
        return evidence;
    }

    private float[] embedOnce(String normalizedQuestion) {
        if (embeddingModelProvider == null) {
            return null;
        }
        try {
            EmbeddingModel model = embeddingModelProvider.getIfAvailable();
            if (model == null) {
                return null;
            }
            return model.embed(normalizedQuestion).content().vector();
        } catch (RuntimeException failure) {
            log.warn("Reception retrieval embedding failed, fall back to provider-side embedding, type={}",
                failure.getClass().getSimpleName());
            return null;
        }
    }

    private List<KnowledgeEvidence> doRetrieve(String tenantId, String question, float[] queryVector) {
        int topK = properties.getRagTopK();
        double minScore = properties.getRagMinScore();
        Date now = new Date();
        List<VectorCandidate> vector = queryVector == null
            ? vectorSearch.search(tenantId, question, topK, minScore)
            : vectorSearch.searchWithVector(tenantId, question, topK, minScore, queryVector);
        List<NailKnowledgeEntry> entries = entryMapper.selectList(Wrappers.<NailKnowledgeEntry>lambdaQuery()
            .eq(NailKnowledgeEntry::getTenantId, tenantId)
            .eq(NailKnowledgeEntry::getStatus, "ACTIVE")
            .eq(NailKnowledgeEntry::getDelFlag, "0")
            .and(item -> item.isNull(NailKnowledgeEntry::getEffectiveTime)
                .or().le(NailKnowledgeEntry::getEffectiveTime, now))
            .and(item -> item.isNull(NailKnowledgeEntry::getExpiresTime)
                .or().gt(NailKnowledgeEntry::getExpiresTime, now))
            .orderByDesc(NailKnowledgeEntry::getUpdateTime)
            .last("limit 200"));

        Set<Long> loadedIds = entries.stream().map(NailKnowledgeEntry::getId)
            .collect(java.util.stream.Collectors.toSet());
        List<Long> missingVectorIds = vector.stream().map(VectorCandidate::entryId)
            .filter(id -> !loadedIds.contains(id)).distinct().toList();
        if (!missingVectorIds.isEmpty()) {
            entries.addAll(entryMapper.selectList(Wrappers.<NailKnowledgeEntry>lambdaQuery()
                .eq(NailKnowledgeEntry::getTenantId, tenantId)
                .eq(NailKnowledgeEntry::getStatus, "ACTIVE")
                .eq(NailKnowledgeEntry::getDelFlag, "0")
                .and(item -> item.isNull(NailKnowledgeEntry::getEffectiveTime)
                    .or().le(NailKnowledgeEntry::getEffectiveTime, now))
                .and(item -> item.isNull(NailKnowledgeEntry::getExpiresTime)
                    .or().gt(NailKnowledgeEntry::getExpiresTime, now))
                .in(NailKnowledgeEntry::getId, missingVectorIds)));
        }

        Map<Long, VectorCandidate> vectorByEntry = new HashMap<>();
        vector.forEach(candidate -> vectorByEntry.merge(candidate.entryId(), candidate,
            (left, right) -> left.score() >= right.score() ? left : right));
        List<String> terms = terms(question);
        List<ScoredEntry> scored = new ArrayList<>();
        for (NailKnowledgeEntry entry : entries) {
            if (!tenantId.equals(entry.getTenantId()) || !"ACTIVE".equals(entry.getStatus())
                || "1".equals(entry.getDelFlag())
                || (entry.getEffectiveTime() != null && entry.getEffectiveTime().after(now))
                || (entry.getExpiresTime() != null && !entry.getExpiresTime().after(now))) {
                continue;
            }
            VectorCandidate vectorHit = vectorByEntry.get(entry.getId());
            double vectorScore = vectorHit != null && entry.getVersion() != null
                && vectorHit.version() == entry.getVersion() ? vectorHit.score() : 0D;
            double keywordScore = keywordScore(entry, terms);
            if (vectorScore <= 0D && keywordScore <= 0D) {
                continue;
            }
            // minScore 是召回质量门槛：向量分或关键词分任一达标即可入选；
            // 融合分只用于排序。若对融合分再用同一阈值，向量命中会被权重稀释误杀。
            double combined = vectorScore > 0D
                ? vectorScore * 0.82D + keywordScore * 0.18D
                : keywordScore;
            if (vectorScore < minScore && keywordScore < minScore) {
                continue;
            }
            scored.add(new ScoredEntry(entry, combined));
        }
        return scored.stream()
            .sorted(Comparator.comparingDouble(ScoredEntry::score).reversed()
                .thenComparing(item -> item.entry().getId()))
            .limit(Math.min(3, topK))
            .map(item -> new KnowledgeEvidence(item.entry().getId(), item.entry().getVersion(),
                item.entry().getTitle(), item.entry().getContent(), item.entry().getEntryType(), item.score()))
            .toList();
    }

    private static double keywordScore(NailKnowledgeEntry entry, List<String> terms) {
        if (terms.isEmpty()) {
            return 0D;
        }
        String title = lower(entry.getTitle());
        String content = lower(entry.getContent());
        int matched = 0;
        int titleMatched = 0;
        int longestMatchLen = 0;
        for (String term : terms) {
            if (title.contains(term)) {
                titleMatched++;
                matched++;
                longestMatchLen = Math.max(longestMatchLen, term.length());
            } else if (content.contains(term)) {
                matched++;
                longestMatchLen = Math.max(longestMatchLen, term.length());
            }
        }
        if (matched == 0) {
            return 0D;
        }
        // BM25 风格饱和度缩放：长句提问时避免分母过大稀释核心词命中得分
        double effectiveDenominator = Math.min(terms.size(), Math.max(2.0D, matched + 1.5D));
        double recall = Math.min(1D, (double) matched / effectiveDenominator);
        double titleBoost = Math.min(0.25D, ((double) titleMatched / Math.max(1D, effectiveDenominator)) * 0.30D);
        double phraseBoost = longestMatchLen >= 3 ? 0.10D : 0D;
        return Math.min(1D, recall * 0.78D + titleBoost + phraseBoost);
    }

    static List<String> terms(String question) {
        if (question == null || question.isBlank()) {
            return List.of();
        }
        String normalized = question.toLowerCase(Locale.ROOT)
            .replaceAll("[\\p{P}\\p{S}\\s]+", " ").trim();
        // 剥离常见中文寒暄与停用词，避免长句中的无效 bigram 稀释检索分
        for (String stop : STOP_WORDS) {
            if (stop.length() >= 2) {
                normalized = normalized.replace(stop, " ");
            }
        }
        normalized = normalized.replaceAll("\\s+", " ").trim();
        Set<String> result = new LinkedHashSet<>();
        for (String token : normalized.split(" ")) {
            if (token.length() >= 2 && !STOP_WORDS.contains(token)) {
                result.add(token);
            }
            if (token.matches(".*[\\p{IsHan}].*") && token.length() > 2) {
                for (int index = 0; index < token.length() - 1; index++) {
                    String bigram = token.substring(index, index + 2);
                    if (!STOP_WORDS.contains(bigram)) {
                        result.add(bigram);
                    }
                }
            }
        }
        return List.copyOf(result);
    }

    private static String lower(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT);
    }

    private record ScoredEntry(NailKnowledgeEntry entry, double score) {
    }
}
