package org.ruoyi.nail.touch.gateway;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@ConditionalOnProperty(prefix = "nail.touch", name = "mock-enabled", havingValue = "true")
public class MockTouchDeliveryGateway implements TouchDeliveryGateway {
    @Override
    public boolean supports(String channelCode) {
        return true;
    }

    @Override
    public void deliver(TouchDeliveryCommand command) {
        log.info("Mock touch delivered, tenantId={}, taskId={}, channel={}, type={}",
            command.tenantId(), command.taskId(), command.channelCode(), command.taskType());
    }
}

