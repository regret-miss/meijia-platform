package org.ruoyi.nail.ordermessage.config;

import org.mybatis.spring.annotation.MapperScan;
import org.ruoyi.nail.ordermessage.mapper.NailOrderConversationMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;

/**
 * Order-message domain wiring; shares the nail.consumer switch with the open consumer endpoints.
 * Outbox writing reuses the NailOutboxMapper already registered by TradeConfiguration.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "nail.consumer", name = "enabled", havingValue = "true")
@MapperScan(basePackageClasses = NailOrderConversationMapper.class,
    annotationClass = org.apache.ibatis.annotations.Mapper.class)
public class OrderMessageConfiguration {
}
