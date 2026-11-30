package org.ruoyi.nail.payment.config;

import org.mybatis.spring.annotation.MapperScan;
import org.ruoyi.nail.payment.mapper.NailPaymentMapper;
import org.ruoyi.nail.payment.service.MockPaymentProvider;
import org.ruoyi.nail.payment.service.PaymentPayerResolver;
import org.ruoyi.nail.payment.service.PaymentProvider;
import org.ruoyi.nail.payment.service.PaymentProviderRouter;
import org.ruoyi.nail.payment.service.WechatPaymentProvider;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import java.util.Arrays;
import java.util.List;

/** Payment domain wiring; disable with nail.trade.enabled=false. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "nail.trade", name = "enabled", havingValue = "true", matchIfMissing = true)
@MapperScan(basePackageClasses = NailPaymentMapper.class,
    annotationClass = org.apache.ibatis.annotations.Mapper.class)
@EnableConfigurationProperties({PaymentProperties.class, WechatPayProperties.class})
public class PaymentConfiguration {

    /**
     * 生产护栏：prod profile 下 active-provider=MOCK 会让真实订单静默走假支付，必须拒绝启动。
     * 本地用 prod profile 联调时，可显式设置 nail.payment.allow-mock-in-prod=true 放行。
     */
    @Bean
    public SmartInitializingSingleton nailPaymentMockProviderGuard(PaymentProperties properties, Environment environment) {
        return () -> {
            if (isProdProfile(environment) && "MOCK".equalsIgnoreCase(properties.getActiveProvider())
                && !properties.isAllowMockInProd()) {
                throw new IllegalStateException("nail.payment.active-provider=MOCK must not be used with the prod profile: "
                    + "configure a real provider (e.g. WECHAT) or set nail.payment.allow-mock-in-prod=true "
                    + "for local trials only");
            }
        };
    }

    private static boolean isProdProfile(Environment environment) {
        return Arrays.stream(environment.getActiveProfiles()).anyMatch(profile -> profile.equals("prod"));
    }

    @Bean
    public PaymentProvider mockPaymentProvider(PaymentProperties properties) {
        return new MockPaymentProvider(properties);
    }

    /** Requires nail.payment.wechat.enabled=true plus merchant credentials per tenant route. */
    @Bean
    @ConditionalOnProperty(prefix = "nail.payment.wechat", name = "enabled", havingValue = "true")
    public PaymentProvider wechatPaymentProvider(WechatPayProperties properties,
        ObjectProvider<PaymentPayerResolver> payerResolvers,
        com.fasterxml.jackson.databind.ObjectMapper json) {
        return new WechatPaymentProvider(properties, payerResolvers, json);
    }

    @Bean
    public PaymentProviderRouter paymentProviderRouter(List<PaymentProvider> providers) {
        return new PaymentProviderRouter(providers);
    }
}
