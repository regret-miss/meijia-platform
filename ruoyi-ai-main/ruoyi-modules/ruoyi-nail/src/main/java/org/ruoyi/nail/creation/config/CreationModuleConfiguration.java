package org.ruoyi.nail.creation.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;

@Configuration
@EnableScheduling
@EnableConfigurationProperties(CreationProperties.class)
public class CreationModuleConfiguration {

    @Bean("nailCreationExecutor")
    public Executor nailCreationExecutor(CreationProperties properties) {
        int concurrency = Math.max(1, properties.getWorkerConcurrencyPerTenant());
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(concurrency);
        executor.setMaxPoolSize(Math.min(20, concurrency * 5));
        executor.setQueueCapacity(Math.max(20, properties.getQueueMaxPerTenant() * 5));
        executor.setThreadNamePrefix("nail-creation-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        executor.initialize();
        return executor;
    }
}
