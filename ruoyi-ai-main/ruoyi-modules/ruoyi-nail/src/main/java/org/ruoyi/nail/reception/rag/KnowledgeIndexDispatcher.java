package org.ruoyi.nail.reception.rag;

public interface KnowledgeIndexDispatcher {
    void dispatch(String tenantId, Long entryId);

    void remove(String tenantId, Long entryId, Integer indexedVersion, Integer currentVersion);
}
