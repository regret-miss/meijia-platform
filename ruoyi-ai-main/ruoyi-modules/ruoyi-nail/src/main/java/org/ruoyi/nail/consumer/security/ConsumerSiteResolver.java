package org.ruoyi.nail.consumer.security;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.consumer.config.ConsumerProperties;
import org.ruoyi.nail.consumer.mapper.ConsumerIdentityMapper;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;

@RequiredArgsConstructor
public class ConsumerSiteResolver {
    private final ConsumerProperties properties;
    private final ConsumerIdentityMapper mapper;

    public ConsumerProperties.Site require(String siteKey) {
        ConsumerProperties.Site site = siteKey == null ? null : properties.getSites().get(siteKey);
        if (site == null || !site.isEnabled() || mapper.activeTenant(site.getTenantId()) != 1) {
            throw new NailBusinessException(NailErrorCode.CONSUMER_SITE_INVALID);
        }
        return site;
    }
}
