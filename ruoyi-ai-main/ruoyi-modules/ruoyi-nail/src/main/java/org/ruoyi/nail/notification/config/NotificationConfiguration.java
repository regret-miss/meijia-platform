package org.ruoyi.nail.notification.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Notification domain wiring. No @MapperScan here on purpose: org.ruoyi.nail.notification.mapper is
 * already scanned by TradeConfiguration (via the NailOutboxMapper basePackageClasses), and a second
 * scan of the same package would register duplicate mapper bean definitions under
 * Boot's no-bean-definition-overriding default. The dispatcher is a plain @Component like
 * TouchDispatchJob, so scheduling is owned by the application, not this module.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(NotificationChannelProperties.class)
public class NotificationConfiguration {
}
