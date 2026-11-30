package org.ruoyi.nail.aftersale.rule;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;

/**
 * 售后规则的装配：<b>必须跟 {@code nail.trade} 而不是 {@code nail.consumer}</b>。
 * 规则的 Mapper 单独放在本包，就是为了不落进 {@code AfterSaleConfiguration} 的
 * consumer 门控扫描——规则是门店经营配置，消费者入口关闭时配置页与申请闸门仍要在。
 * （{@code AfterSaleService} 本身是 {@code @Service}，不受门控影响。）
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "nail.trade", name = "enabled", havingValue = "true", matchIfMissing = true)
@MapperScan(basePackageClasses = NailAfterSaleRuleMapper.class,
    annotationClass = org.apache.ibatis.annotations.Mapper.class)
public class AfterSaleRuleConfiguration {
}