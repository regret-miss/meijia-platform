package org.ruoyi.nail.trade;

import org.mybatis.spring.annotation.MapperScan;
import org.ruoyi.nail.notification.mapper.NailOutboxMapper;
import org.ruoyi.nail.trade.mapper.NailOrderMapper;
import org.ruoyi.nail.trade.mapper.NailQuoteMapper;
import org.ruoyi.nail.trade.mapper.TradeCatalogMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;

/** Trade domain wiring; disable with nail.trade.enabled=false. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "nail.trade", name = "enabled", havingValue = "true", matchIfMissing = true)
@MapperScan(basePackageClasses = {NailOrderMapper.class, NailOutboxMapper.class},
    annotationClass = org.apache.ibatis.annotations.Mapper.class)
public class TradeConfiguration {
}
