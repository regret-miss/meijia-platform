package org.ruoyi.nail.reception.rag;

import java.util.List;

public interface TenantVectorSearch {
    List<VectorCandidate> search(String tenantId, String query, int topK, double minScore);

    /**
     * 使用预计算的问题向量检索：与缓存层共享一次 embedding，避免同一问题被编码两次。
     * 默认实现退化为 {@link #search}（旧实现可继续自行编码）。
     */
    default List<VectorCandidate> searchWithVector(String tenantId, String query, int topK,
                                                   double minScore, float[] queryVector) {
        return search(tenantId, query, topK, minScore);
    }
}

