package org.ruoyi.nail.touch.gateway;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class TouchDeliveryGatewayRouter {
    private final List<TouchDeliveryGateway> gateways;

    public void deliver(TouchDeliveryCommand command) {
        gateways.stream()
            .filter(gateway -> gateway.supports(command.channelCode()))
            .findFirst()
            .orElseThrow(() -> new IllegalStateException("未找到触达发送器"))
            .deliver(command);
    }
}
