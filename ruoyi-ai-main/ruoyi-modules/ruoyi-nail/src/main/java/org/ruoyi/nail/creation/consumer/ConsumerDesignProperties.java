package org.ruoyi.nail.creation.consumer;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Data
@Validated
@ConfigurationProperties("nail.consumer-design")
public class ConsumerDesignProperties {
    /** Includes the first generation. Worker transport recovery is governed separately by creation.retry-max. */
    @Min(1) @Max(20)
    private int maxAttemptsPerSession = 3;
    /** Missing tenant/model pricing denies paid work and produces a handoff, never an unlimited default. */
    private java.util.Map<String, Budget> budgets = new java.util.LinkedHashMap<>();

    @Data public static class Budget {
        private long dailyLimitCent;
        private int dailyMaxCalls;
        private java.util.Map<String, java.util.Map<String,Integer>> modelCostCent = new java.util.LinkedHashMap<>();
        public Integer price(String provider, String model) {
            var models = modelCostCent.get(provider);
            return models == null ? null : models.get(model);
        }
    }
}
