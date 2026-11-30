package org.ruoyi.nail.reception.document;

import org.ruoyi.common.oss.entity.UploadResult;
import org.ruoyi.common.oss.factory.OssFactory;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;

@Component
public class RuoYiKnowledgeDocumentStorage implements KnowledgeDocumentStorage {

    @Override
    public String store(String tenantId, Long documentId, String fileName, byte[] content, String mimeType) {
        String safeName = fileName.replaceAll("[^a-zA-Z0-9._-]", "_");
        String key = "tenant/" + tenantId + "/knowledge/documents/" + documentId + "/" + safeName;
        UploadResult upload = OssFactory.instance().upload(
            new ByteArrayInputStream(content), key, (long) content.length, mimeType);
        return upload.getFilename();
    }

    @Override
    public void delete(String objectKey) {
        if (objectKey != null && !objectKey.isBlank()) {
            OssFactory.instance().delete(objectKey);
        }
    }
}
