package org.ruoyi.nail.artisan.config;

import jakarta.validation.constraints.NotNull;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@Data
@Validated
@ConfigurationProperties(prefix = "nail.artisan")
public class ArtisanProperties {
    private boolean enabled = true;
    /** Offer acceptance window; overdue offers are expired by the scheduled job. */
    @NotNull
    private Duration acceptTtl = Duration.ofMinutes(30);
}
