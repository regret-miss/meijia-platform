package org.ruoyi.nail.measure;

import jakarta.annotation.PostConstruct;
import jakarta.validation.constraints.*;
import lombok.Data;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.validation.annotation.Validated;

/**
 * 测量任务链装配（口径对齐 ExperienceConfiguration）。挂在 nail.consumer.enabled 之下：
 * 测量是消费者侧能力，消费者域关闭时整套 bean 不存在。
 */
@Configuration
@EnableScheduling
@EnableConfigurationProperties(MeasureConfiguration.Properties.class)
@ConditionalOnProperty(prefix = "nail.consumer", name = "enabled", havingValue = "true")
public class MeasureConfiguration {

    @Data
    @Validated
    @ConfigurationProperties("nail.measure")
    public static class Properties {
        /** 总开关；开启即要求 modelPath 指向已导出的 RF-DETR ONNX（启动校验 fail-fast）。 */
        private boolean enabled = false;
        /** 模型文件绝对路径，如 F:\nail_project\output\onnx_nail_seg_ep79\rfdetr-seg-nano.onnx（约 123MB，不入库）。 */
        @NotBlank private String modelPath = "";
        @Min(1) @Max(8) private int maxActivePerTenant = 3;
        @Min(1) @Max(30) private int maxDetections = 15;
        /** 瞬时故障（IO 抖动等）的重试次数；业务性失败不重试（见 MeasureWorker.TERMINAL_FAILURES）。 */
        @Min(0) @Max(5) private int maxRetries = 2;
        /** 解码阈值口径与训练对拍一致（0.4），改动必须回 F:\nail_project 重跑 ParityCheck。 */
        @DecimalMin("0.1") @DecimalMax("0.9") private double scoreThreshold = 0.4;
    }

    @Bean
    public MeasureStartupCheck measureStartupCheck(Properties properties) {
        return new MeasureStartupCheck(properties);
    }

    record MeasureStartupCheck(Properties properties) {
        @PostConstruct
        public void check() {
            if (properties.isEnabled() && properties.getModelPath().isBlank()) {
                throw new IllegalStateException("nail.measure.model-path is required when nail.measure.enabled=true");
            }
        }
    }
}
