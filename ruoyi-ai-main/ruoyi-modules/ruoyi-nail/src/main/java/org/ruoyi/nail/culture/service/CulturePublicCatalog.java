package org.ruoyi.nail.culture.service;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.consumer.security.ConsumerSiteResolver;
import org.ruoyi.nail.culture.config.CultureProperties;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import static org.ruoyi.nail.culture.service.CultureContentTypes.*;

@RequiredArgsConstructor
public class CulturePublicCatalog {
    private final CultureContentService content;
    private final ConsumerSiteResolver sites;
    private final CultureProperties properties;

    public CatalogPage list(String siteKey, Long after) {
        var site = sites.require(siteKey); var scope = scope(siteKey);
        return content.catalog(site.getTenantId(), scope.region(), scope.channel(), after);
    }
    public PublicCard get(String siteKey, Long id) {
        var site = sites.require(siteKey); var scope = scope(siteKey);
        return content.publicCard(site.getTenantId(), id, scope.region(), scope.channel());
    }
    public byte[] image(String siteKey, Long id) {
        var site = sites.require(siteKey); var scope = scope(siteKey);
        return content.displayImage(site.getTenantId(), id, scope.region(), scope.channel());
    }
    private CultureProperties.PublicationScope scope(String siteKey) {
        var scope = properties.getSites().get(siteKey);
        if (scope == null || scope.region() == null || !scope.region().matches("[A-Z]{2}(-[A-Z0-9]{1,6})?") || scope.channel() == null) {
            throw new NailBusinessException(NailErrorCode.CONSUMER_SITE_INVALID);
        }
        return scope;
    }
}
