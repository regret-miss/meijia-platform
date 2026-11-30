package org.ruoyi.nail.creation.media;

import org.ruoyi.nail.creation.provider.GeneratedImage;

public interface CreationMediaStorage {
    StoredCreationMedia storeResult(String tenantId, Long taskId, Long resultId, GeneratedImage image);

    String resolvePreviewUrl(String objectKey);

    byte[] readResult(String objectKey, long maxBytes);

    void delete(String objectKey);
}
