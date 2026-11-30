package org.ruoyi.nail.dashboard.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.ZoneId;

@Data
@Validated
@ConfigurationProperties(prefix = "nail.dashboard")
public class DashboardProperties {
    @NotNull
    private ZoneId zoneId = ZoneId.of("Asia/Shanghai");
    @Min(1)
    @Max(366)
    private int maxRangeDays = 90;
}
