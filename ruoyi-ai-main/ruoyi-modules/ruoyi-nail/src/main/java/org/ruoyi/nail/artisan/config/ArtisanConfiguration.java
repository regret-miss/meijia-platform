package org.ruoyi.nail.artisan.config;

import org.mybatis.spring.annotation.MapperScan;
import org.ruoyi.nail.artisan.mapper.NailArtisanMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** Artisan domain wiring; follows the trade gate so disabling nail.trade also disables dispatch. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "nail.trade", name = "enabled", havingValue = "true", matchIfMissing = true)
@MapperScan(basePackageClasses = NailArtisanMapper.class,
    annotationClass = org.apache.ibatis.annotations.Mapper.class)
@EnableConfigurationProperties(ArtisanProperties.class)
public class ArtisanConfiguration {
}
