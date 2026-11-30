package org.ruoyi.nail.booking.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Data
@Validated
@ConfigurationProperties(prefix = "nail.booking")
public class BookingProperties {
    @Min(1)
    @Max(365)
    private int defaultRefillCycleDays = 21;

    /** 单个时段可同时接待的最大人数（座位制）。默认 3，可在 yml 覆盖。 */
    @Min(1)
    @Max(10)
    private int maxSlotCapacity = 3;
}
