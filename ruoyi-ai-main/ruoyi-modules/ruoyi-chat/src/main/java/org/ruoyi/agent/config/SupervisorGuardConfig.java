package org.ruoyi.agent.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * 注册 Supervisor 护栏配置。护栏逻辑在 ChatServiceFacade，这里只负责属性装配。
 */
@Configuration
@EnableConfigurationProperties(SupervisorGuardProperties.class)
public class SupervisorGuardConfig {
}
