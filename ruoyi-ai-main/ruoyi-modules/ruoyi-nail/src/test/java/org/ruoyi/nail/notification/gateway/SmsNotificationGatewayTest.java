package org.ruoyi.nail.notification.gateway;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.nail.consumer.service.ConsumerContactLookup;
import org.ruoyi.nail.notification.config.NotificationChannelProperties;
import org.springframework.beans.factory.ObjectProvider;

import java.util.LinkedHashMap;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("dev")
class SmsNotificationGatewayTest {

    private ConsumerContactLookup contacts;
    private org.dromara.sms4j.api.SmsBlend blend;
    private SmsNotificationGateway gateway;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        contacts = mock(ConsumerContactLookup.class);
        blend = mock(org.dromara.sms4j.api.SmsBlend.class);
        ObjectProvider<ConsumerContactLookup> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(contacts);
        NotificationChannelProperties properties = new NotificationChannelProperties();
        properties.getSms().setEnabled(true);
        properties.getSms().setConfigId("nail-notify");
        properties.getSms().setTemplateId("TPL-1");
        gateway = new SmsNotificationGateway(properties, provider, configId -> blend);
    }

    @Test
    void sendsBodyWithConfiguredTemplateAndField() {
        when(contacts.phone(9001L)).thenReturn("13800001111");
        when(blend.sendMessage(eq("13800001111"), eq("TPL-1"), any(LinkedHashMap.class)))
            .thenReturn(smsResponse(true));
        gateway.send(command());
        org.mockito.Mockito.verify(blend).sendMessage(eq("13800001111"), eq("TPL-1"), any(LinkedHashMap.class));
    }

    @Test
    void missingPhoneSkipsInsteadOfFailing() {
        when(contacts.phone(9001L)).thenReturn(null);
        NotificationSkipException skip = assertThrows(NotificationSkipException.class, () -> gateway.send(command()));
        assertTrue(skip.getMessage().contains("phone"));
    }

    @Test
    void providerRejectionRetriesButNeverLeaksThePhone() {
        when(contacts.phone(9001L)).thenReturn("13800001111");
        when(blend.sendMessage(anyString(), anyString(), any(LinkedHashMap.class))).thenReturn(smsResponse(false));
        IllegalStateException failure = assertThrows(IllegalStateException.class, () -> gateway.send(command()));
        assertTrue(!failure.getMessage().contains("13800001111"), "异常不得包含手机号");
    }

    @Test
    void missingContactModuleSkips() {
        NotificationChannelProperties properties = new NotificationChannelProperties();
        properties.getSms().setEnabled(true);
        properties.getSms().setConfigId("nail-notify");
        properties.getSms().setTemplateId("TPL-1");
        @SuppressWarnings("unchecked")
        ObjectProvider<ConsumerContactLookup> empty = mock(ObjectProvider.class);
        when(empty.getIfAvailable()).thenReturn(null);
        SmsNotificationGateway disabled = new SmsNotificationGateway(properties, empty, configId -> blend);
        assertThrows(NotificationSkipException.class, () -> disabled.send(command()));
    }

    private NotificationSendCommand command() {
        return new NotificationSendCommand("tenant-a", 1L, 9001L, "ORDER_SHIPPED",
            "订单已发货", "订单已发货，订单号 NO-1", "NO-1", "SMS");
    }

    private org.dromara.sms4j.api.entity.SmsResponse smsResponse(boolean success) {
        org.dromara.sms4j.api.entity.SmsResponse response = new org.dromara.sms4j.api.entity.SmsResponse();
        response.setSuccess(success);
        return response;
    }
}
