package org.ruoyi.nail.culture.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validator;
import org.ruoyi.nail.culture.mapper.CultureMapper;
import org.ruoyi.nail.culture.service.CultureLicenseService;
import org.ruoyi.nail.culture.service.CultureCommands;
import org.ruoyi.nail.culture.service.CultureContentService;
import org.ruoyi.nail.culture.service.CultureAssetService;
import org.ruoyi.nail.culture.mapper.CultureContentMapper;
import org.ruoyi.nail.culture.media.CulturePrivateStorage;
import org.ruoyi.nail.catalog.media.StyleImageValidator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import java.time.Clock;

@Configuration(proxyBeanMethods = false)
@org.springframework.boot.context.properties.EnableConfigurationProperties(CultureProperties.class)
public class CultureConfiguration {
    @Bean CultureLicenseService cultureLicenseService(CultureMapper mapper, Validator validator, ObjectMapper json) {
        return new CultureLicenseService(mapper, validator, json, Clock.systemUTC());
    }

    @Bean CultureCommands cultureCommands(CultureMapper mapper, ObjectMapper json) {
        return new CultureCommands(mapper, json);
    }

    @Bean
    @org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(prefix="nail.consumer", name="enabled", havingValue="true")
    org.ruoyi.nail.culture.service.CulturePublicCatalog culturePublicCatalog(CultureContentService content,
        org.ruoyi.nail.consumer.security.ConsumerSiteResolver sites, CultureProperties properties) {
        return new org.ruoyi.nail.culture.service.CulturePublicCatalog(content, sites, properties);
    }

    @Bean CultureAssetService cultureAssetService(CultureContentMapper mapper, CultureMapper cultures,
        CultureCommands commands, CulturePrivateStorage storage, StyleImageValidator images, Validator validator) {
        return new CultureAssetService(mapper, cultures, commands, storage, images, validator);
    }

    @Bean CultureContentService cultureContentService(CultureContentMapper mapper, CultureMapper cultures,
        CultureLicenseService licenses, CultureCommands commands, CulturePrivateStorage storage, Validator validator) {
        return new CultureContentService(mapper, cultures, licenses, commands, storage, validator, Clock.systemUTC());
    }
}
