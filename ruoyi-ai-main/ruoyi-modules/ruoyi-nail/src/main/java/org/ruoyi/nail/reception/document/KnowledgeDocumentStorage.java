package org.ruoyi.nail.reception.document;

public interface KnowledgeDocumentStorage {
    String store(String tenantId, Long documentId, String fileName, byte[] content, String mimeType);

    void delete(String objectKey);
}
