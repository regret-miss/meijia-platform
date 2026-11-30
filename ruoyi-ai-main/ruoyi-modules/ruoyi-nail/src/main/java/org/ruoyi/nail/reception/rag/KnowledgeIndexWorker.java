package org.ruoyi.nail.reception.rag;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingStore;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.domain.NailKnowledgeEntry;
import org.ruoyi.nail.reception.mapper.NailKnowledgeEntryMapper;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;

@Slf4j
@Service
public class KnowledgeIndexWorker implements KnowledgeIndexDispatcher {
    private final NailKnowledgeEntryMapper entryMapper;
    private final ReceptionProperties properties;
    private final ObjectProvider<EmbeddingModel> embeddingModelProvider;
    private final ObjectProvider<EmbeddingStore<TextSegment>> embeddingStoreProvider;

    public KnowledgeIndexWorker(NailKnowledgeEntryMapper entryMapper, ReceptionProperties properties,
                                @Qualifier("nailReceptionEmbeddingModel") ObjectProvider<EmbeddingModel> model,
                                @Qualifier("nailReceptionEmbeddingStore") ObjectProvider<EmbeddingStore<TextSegment>> store) {
        this.entryMapper = entryMapper;
        this.properties = properties;
        this.embeddingModelProvider = model;
        this.embeddingStoreProvider = store;
    }

    @Override
    @Async("nailKnowledgeIndexExecutor")
    public void dispatch(String tenantId, Long entryId) {
        if (!properties.getRedis().isEnabled() || tenantId == null || tenantId.isBlank()) {
            return;
        }
        TenantHelper.dynamic(tenantId, () -> index(tenantId, entryId));
    }

    @Override
    @Async("nailKnowledgeIndexExecutor")
    public void remove(String tenantId, Long entryId, Integer indexedVersion, Integer currentVersion) {
        if (!properties.getRedis().isEnabled() || tenantId == null || tenantId.isBlank() || entryId == null) {
            return;
        }
        try {
            EmbeddingStore<TextSegment> store = embeddingStoreProvider.getObject();
            removeVersions(store, tenantId, entryId, indexedVersion, currentVersion);
        } catch (RuntimeException failure) {
            log.warn("Knowledge vector cleanup failed, tenantId={}, entryId={}, type={}", tenantId,
                entryId, failure.getClass().getSimpleName());
        }
    }

    private void index(String tenantId, Long entryId) {
        Date now = new Date();
        if (entryMapper.claimForIndexing(tenantId, entryId, now) != 1) {
            return;
        }
        try {
            NailKnowledgeEntry entry = entryMapper.selectOne(Wrappers.<NailKnowledgeEntry>lambdaQuery()
                .eq(NailKnowledgeEntry::getTenantId, tenantId).eq(NailKnowledgeEntry::getId, entryId)
                .eq(NailKnowledgeEntry::getDelFlag, "0").last("limit 1"), false);
            if (entry == null) {
                return;
            }
            EmbeddingModel model = embeddingModelProvider.getObject();
            EmbeddingStore<TextSegment> store = embeddingStoreProvider.getObject();
            removeVersions(store, tenantId, entryId, entry.getIndexedVersion());
            Metadata metadata = new Metadata()
                .put("tenant_id", tenantId)
                .put("entry_id", String.valueOf(entryId))
                .put("version", String.valueOf(entry.getVersion()))
                .put("embedding_model", properties.getEmbeddingModel());
            TextSegment segment = TextSegment.from(entry.getTitle() + "\n" + entry.getContent(), metadata);
            Embedding embedding = model.embed(segment).content();
            if (embedding.dimension() != properties.getRedis().getDimension()) {
                throw new IllegalStateException("Embedding dimension mismatch: actual=" + embedding.dimension()
                    + ", configured=" + properties.getRedis().getDimension());
            }
            store.addAll(List.of(vectorId(tenantId, entryId, entry.getVersion())),
                List.of(embedding), List.of(segment));
            entryMapper.markIndexed(tenantId, entryId, properties.getEmbeddingModel(),
                embedding.dimension(), new Date());
        } catch (RuntimeException failure) {
            entryMapper.markIndexFailed(tenantId, entryId, new Date());
            log.warn("Knowledge indexing failed, tenantId={}, entryId={}, type={}", tenantId, entryId,
                failure.getClass().getSimpleName());
        }
    }

    static void removeVersions(EmbeddingStore<TextSegment> store, String tenantId, Long entryId,
                               Integer... versions) {
        LinkedHashSet<String> ids = new LinkedHashSet<>();
        for (Integer version : versions) {
            if (version != null && version > 0) {
                ids.add(vectorId(tenantId, entryId, version));
            }
        }
        if (!ids.isEmpty()) {
            store.removeAll(ids);
        }
    }

    static String vectorId(String tenantId, Long entryId, Integer version) {
        return "nail-kb-" + tenantId + "-" + entryId + "-v" + version;
    }
}
