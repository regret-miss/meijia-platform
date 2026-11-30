package org.ruoyi.nail.touch.gateway;

public interface TouchDeliveryGateway {
    boolean supports(String channelCode);

    void deliver(TouchDeliveryCommand command);
}

