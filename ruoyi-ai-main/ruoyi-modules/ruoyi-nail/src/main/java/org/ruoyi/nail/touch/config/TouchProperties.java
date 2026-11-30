package org.ruoyi.nail.touch.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

@Data
@Validated
@ConfigurationProperties(prefix = "nail.touch")
public class TouchProperties {
    private boolean enabled = true;
    private boolean mockEnabled = false;
    @Min(1)
    @Max(1000)
    private int dispatchBatchSize = 200;
    @Min(1)
    @Max(10)
    private int maxAttempts = 3;
    @NotNull
    private Duration sendingTimeout = Duration.ofMinutes(5);
    /**
     * 静默时段（P0 执行文档：触达开启前必须具备静默时段）。
     * quiet-hours-enabled=true 时，落点在窗口内的提醒统一平移到窗口结束时刻。
     * 跨天窗口（如 22:00-09:00）与同天窗口（如 13:00-15:00）都支持。
     */
    private boolean quietHoursEnabled = true;
    @NotNull
    private LocalTime quietHoursStart = LocalTime.parse("22:00", DateTimeFormatter.ofPattern("HH:mm"));
    @NotNull
    private LocalTime quietHoursEnd = LocalTime.parse("09:00", DateTimeFormatter.ofPattern("HH:mm"));

    public boolean inQuietHours(LocalTime time) {
        if (quietHoursStart.equals(quietHoursEnd)) {
            return false;
        }
        if (quietHoursStart.isBefore(quietHoursEnd)) {
            return !time.isBefore(quietHoursStart) && time.isBefore(quietHoursEnd);
        }
        return !time.isBefore(quietHoursStart) || time.isBefore(quietHoursEnd);
    }
}

