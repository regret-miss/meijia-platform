package org.ruoyi.nail.fulfillment.config;

import org.mybatis.spring.annotation.MapperScan;
import org.ruoyi.nail.fulfillment.mapper.NailFulfillmentMapper;
import org.ruoyi.nail.fulfillment.sla.NailFulfillmentSlaMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Fulfillment domain wiring; follows the trade gate so disabling nail.trade also disables fulfillment.
 * 承诺 SLA（V065）的 Mapper 也在本门控下注册：它是履约域的一部分，且与消费者入口是否开启无关。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "nail.trade", name = "enabled", havingValue = "true", matchIfMissing = true)
@MapperScan(basePackageClasses = {NailFulfillmentMapper.class, NailFulfillmentSlaMapper.class},
    annotationClass = org.apache.ibatis.annotations.Mapper.class)
@EnableConfigurationProperties({FulfillmentProperties.class, LogisticsCallbackProperties.class})
public class FulfillmentConfiguration {
}
