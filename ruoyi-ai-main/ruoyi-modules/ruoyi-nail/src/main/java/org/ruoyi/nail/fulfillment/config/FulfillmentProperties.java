package org.ruoyi.nail.fulfillment.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Data
@Validated
@ConfigurationProperties(prefix = "nail.fulfillment")
public class FulfillmentProperties {
    private boolean enabled = true;
    /** Shipments still SHIPPED after this many days are auto-received by the scheduled job. */
    @Min(1)
    @Max(90)
    private int autoConfirmDays = 7;
}
