package org.ruoyi.nail.fulfillment.job;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.nail.fulfillment.config.FulfillmentProperties;
import org.ruoyi.nail.fulfillment.service.FulfillmentService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Auto-receives shipments still SHIPPED past their auto_confirm_deadline. */
@Slf4j
@Component
@RequiredArgsConstructor
public class AutoReceiveJob {

    private final FulfillmentService fulfillmentService;
    private final FulfillmentProperties properties;

    @Scheduled(fixedDelayString = "${nail.fulfillment.auto-receive-interval:PT60S}")
    public void autoReceiveDueShipments() {
        if (!properties.isEnabled()) {
            return;
        }
        int received = fulfillmentService.autoReceive();
        if (received > 0) {
            log.info("Auto-received {} shipments past the auto-confirm deadline", received);
        }
    }
}
