package org.ruoyi.nail.aftersale.config;

import org.mybatis.spring.annotation.MapperScan;
import org.ruoyi.nail.aftersale.mapper.NailAfterSaleActionMapper;
import org.ruoyi.nail.aftersale.mapper.NailAfterSaleMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;

/**
 * After-sale domain wiring; follows the consumer gate used by the other consumer-centric domains
 * so the whole module (including its admin endpoints) disappears together with nail.consumer.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "nail.consumer", name = "enabled", havingValue = "true")
@MapperScan(basePackageClasses = {NailAfterSaleMapper.class, NailAfterSaleActionMapper.class},
    annotationClass = org.apache.ibatis.annotations.Mapper.class)
public class AfterSaleConfiguration {
}
