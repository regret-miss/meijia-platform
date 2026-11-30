package org.ruoyi.nail.touch.gateway;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(Ordered.LOWEST_PRECEDENCE)
public class UnavailableTouchDeliveryGateway implements TouchDeliveryGateway {
    @Override
    public boolean supports(String channelCode) {
        return true;
    }

    @Override
    public void deliver(TouchDeliveryCommand command) {
        throw new IllegalStateException("未配置渠道 " + command.channelCode() + " 的触达发送器");
    }
}

