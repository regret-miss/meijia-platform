package org.ruoyi.nail.reception.rag;

import java.util.List;

/**
 * RAG 证据缓存：按「租户 + 归一化问题」缓存检索结果。
 *
 * <p>命中缓存时跳过向量检索（embedding 调用 + Redis KNN）与知识库查询，
 * 是高频重复问题场景下的延迟/成本优化；语义不变性问题由缓存键归一化保证。</p>
 *
 * <p>一致性约定：知识条目变更（增删改/审核/撤销/重建索引）必须调用
 * {@link #invalidate(String)} 主动失效对应租户缓存；TTL（{@code rag-cache-ttl}）
 * 只作兜底，容忍一个 TTL 内的过期漂移。</p>
 */
public interface KnowledgeEvidenceCache {

    /**
     * @return 命中的缓存证据；未命中或缓存不可用返回 null（调用方按未命中路径执行完整检索）
     */
    List<KnowledgeEvidence> get(String tenantId, String normalizedQuestion);

    /**
     * 传入预计算向量版本（与检索共享一次 embedding）。
     * 默认委托 {@link #get(String, String)}，语义缓存实现用向量直接比对。
     */
    default List<KnowledgeEvidence> get(String tenantId, String normalizedQuestion, float[] queryVector) {
        return get(tenantId, normalizedQuestion);
    }

    /** 写入缓存。实现方自行决定空结果是否缓存（建议只缓存非空结果）。 */
    void put(String tenantId, String normalizedQuestion, List<KnowledgeEvidence> evidence);

    /**
     * 传入预计算向量版本的写入，避免再次编码。
     * 默认委托 {@link #put(String, List)}，语义缓存实现直接复用向量。
     */
    default void put(String tenantId, String normalizedQuestion, List<KnowledgeEvidence> evidence,
                     float[] queryVector) {
        put(tenantId, normalizedQuestion, evidence);
    }

    /** 失效指定租户的全部缓存（知识变更时调用）；缓存不可用时为空操作。 */
    void invalidate(String tenantId);
}