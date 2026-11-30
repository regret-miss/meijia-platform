package org.ruoyi.nail.reception.rag;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.domain.NailKnowledgeEntry;
import org.ruoyi.nail.reception.mapper.NailKnowledgeEntryMapper;

import java.util.List;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class TenantKnowledgeRetrieverTest {
    @Mock private NailKnowledgeEntryMapper entryMapper;
    @Mock private TenantVectorSearch vectorSearch;

    @BeforeAll
    static void metadata() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "ragTenantTest");
        assistant.setCurrentNamespace("ragTenantTest");
        TableInfoHelper.initTableInfo(assistant, NailKnowledgeEntry.class);
    }

    @Test
    void foreignTenantEntryIsRejectedEvenIfMapperOrVectorStoreReturnsIt() {
        NailKnowledgeEntry own = entry(1L, "tenant-a", "猫眼甲", "猫眼胶适合冷白皮");
        NailKnowledgeEntry foreign = entry(2L, "tenant-b", "猫眼甲", "不应返回的其他门店内容");
        when(vectorSearch.search("tenant-a", "猫眼甲适合什么肤色", 5, 0.65))
            .thenReturn(List.of(new VectorCandidate(1L, 1, 0.9), new VectorCandidate(2L, 1, 0.99)));
        when(entryMapper.selectList(any())).thenReturn(List.of(own, foreign));
        ReceptionProperties properties = new ReceptionProperties();
        TenantKnowledgeRetriever retriever = new TenantKnowledgeRetriever(entryMapper, vectorSearch, properties, null,
            null);

        List<KnowledgeEvidence> result = retriever.retrieve("tenant-a", "猫眼甲适合什么肤色");

        assertEquals(1, result.size());
        assertEquals(1L, result.get(0).entryId());
    }

    @Test
    void draftRevokedAndExpiredEntriesNeverBecomeEvidence() {
        NailKnowledgeEntry active = entry(1L, "tenant-a", "猫眼甲", "猫眼胶适合冷白皮");
        NailKnowledgeEntry draft = entry(2L, "tenant-a", "猫眼甲", "未审核内容");
        draft.setStatus("DRAFT");
        NailKnowledgeEntry revoked = entry(3L, "tenant-a", "猫眼甲", "已撤销内容");
        revoked.setStatus("REVOKED");
        NailKnowledgeEntry expired = entry(4L, "tenant-a", "猫眼甲", "已过期内容");
        expired.setExpiresTime(new Date(System.currentTimeMillis() - 1_000));
        when(vectorSearch.search("tenant-a", "猫眼甲适合什么肤色", 5, 0.65)).thenReturn(List.of(
            new VectorCandidate(1L, 1, 0.9), new VectorCandidate(2L, 1, 0.99),
            new VectorCandidate(3L, 1, 0.99), new VectorCandidate(4L, 1, 0.99)));
        when(entryMapper.selectList(any())).thenReturn(List.of(active, draft, revoked, expired));
        TenantKnowledgeRetriever retriever = new TenantKnowledgeRetriever(entryMapper, vectorSearch,
            new ReceptionProperties(), null, null);

        List<KnowledgeEvidence> result = retriever.retrieve("tenant-a", "猫眼甲适合什么肤色");

        assertEquals(List.of(1L), result.stream().map(KnowledgeEvidence::entryId).toList());
    }

    @Test
    void vectorHitAboveThresholdIsNotKilledByFusionWeight() {
        // 回归：minScore 只作召回门槛，不得用于过滤加权融合分。
        // 场景：向量分 0.74 过 0.65 阈值，但问题与知识文本关键词重叠弱，
        // 融合分 0.74*0.82 + 弱kw*0.18 < 0.65，旧逻辑会误杀该证据。
        NailKnowledgeEntry own = entry(1L, "tenant-a", "美甲服务价格表", "纯色甲88元时长60分钟");
        when(vectorSearch.search("tenant-a", "你们店的纯色甲是什么风格", 5, 0.65))
            .thenReturn(List.of(new VectorCandidate(1L, 1, 0.74)));
        when(entryMapper.selectList(any())).thenReturn(List.of(own));
        TenantKnowledgeRetriever retriever = new TenantKnowledgeRetriever(entryMapper, vectorSearch,
            new ReceptionProperties(), null, null);

        List<KnowledgeEvidence> result = retriever.retrieve("tenant-a", "你们店的纯色甲是什么风格");

        assertEquals(1, result.size());
        assertEquals(1L, result.get(0).entryId());
    }

    @Test
    void cacheHitSkipsVectorSearchAndDatabaseQuery() {
        KnowledgeEvidence cached = new KnowledgeEvidence(7L, 1, "纯色甲", "纯色甲88元", "STYLE", 0.9D);
        KnowledgeEvidenceCache cache = new KnowledgeEvidenceCache() {
            @Override
            public List<KnowledgeEvidence> get(String tenantId, String normalizedQuestion) {
                return List.of(cached);
            }

            @Override
            public void put(String tenantId, String normalizedQuestion, List<KnowledgeEvidence> evidence) {
                throw new AssertionError("cache hit 后不应再写入");
            }

            @Override
            public void invalidate(String tenantId) {
            }
        };
        TenantKnowledgeRetriever retriever = new TenantKnowledgeRetriever(entryMapper, vectorSearch,
            new ReceptionProperties(), cache, null);

        List<KnowledgeEvidence> result = retriever.retrieve("tenant-a", " 纯色甲价格 ");

        assertEquals(List.of(7L), result.stream().map(KnowledgeEvidence::entryId).toList());
        verifyNoInteractions(vectorSearch, entryMapper);
    }

    private static NailKnowledgeEntry entry(Long id, String tenantId, String title, String content) {
        NailKnowledgeEntry entry = new NailKnowledgeEntry();
        entry.setId(id);
        entry.setTenantId(tenantId);
        entry.setTitle(title);
        entry.setContent(content);
        entry.setEntryType("STYLE");
        entry.setVersion(1);
        entry.setStatus("ACTIVE");
        entry.setDelFlag("0");
        return entry;
    }
}
