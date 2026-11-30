package org.ruoyi.nail.catalog.media;

public interface StyleAssetMediaStorage {
    StoredStyleMedia store(String tenantId, Long assetId, ValidatedStyleImage image);

    String resolvePrivateUrl(String objectKey);

    void delete(String objectKey);
}
