package org.ruoyi.nail.notification.gateway;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.nail.consumer.config.ConsumerProperties;
import org.ruoyi.nail.consumer.provider.WechatMiniProgramClient;
import org.ruoyi.nail.consumer.service.ConsumerContactLookup;
import org.ruoyi.nail.notification.config.NotificationChannelProperties;
import org.springframework.beans.factory.ObjectProvider;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("dev")
class WechatSubscribeNotificationGatewayTest {

    private ConsumerContactLookup contacts;
    private WechatMiniProgramClient client;
    private WechatSubscribeNotificationGateway gateway;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        contacts = mock(ConsumerContactLookup.class);
        client = mock(WechatMiniProgramClient.class);
        ObjectProvider<ConsumerContactLookup> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(contacts);
        NotificationChannelProperties properties = new NotificationChannelProperties();
        properties.getWechatSubscribe().setEnabled(true);
        properties.getWechatSubscribe().setTemplateId("TPL-SUB");
        properties.getWechatSubscribe().setPage("pages/order/index/index");
        ConsumerProperties consumerProperties = new ConsumerProperties();
        ConsumerProperties.Site site = new ConsumerProperties.Site();
        site.setTenantId("tenant-a");
        site.setAppId("wxa111");
        site.setEnabled(true);
        consumerProperties.getSites().put("main", site);
        gateway = new WechatSubscribeNotificationGateway(properties, consumerProperties, provider, client);
    }

    @Test
    void sendsOrderNoAndTitleThroughTheSiteTemplate() {
        when(contacts.openid(9001L, "wxa111")).thenReturn("oX-openid-1");
        when(client.sendSubscribe(any(ConsumerProperties.Site.class), eq("oX-openid-1"), eq("TPL-SUB"),
            eq("pages/order/index/index"), eq("formal"), any(LinkedHashMap.class))).thenReturn(0);
        gateway.send(command());
        org.mockito.Mockito.verify(client).sendSubscribe(any(ConsumerProperties.Site.class), eq("oX-openid-1"),
            eq("TPL-SUB"), eq("pages/order/index/index"), eq("formal"),
            org.mockito.ArgumentMatchers.<Map<String, String>>argThat(data ->
                "NO-1".equals(data.get("character_string1")) && "订单已发货".equals(data.get("thing2"))));
    }

    @Test
    void refusedSubscriptionSkipsInsteadOfRetrying() {
        when(contacts.openid(9001L, "wxa111")).thenReturn("oX-openid-1");
        when(client.sendSubscribe(any(ConsumerProperties.Site.class), anyString(), anyString(), anyString(),
            anyString(), any(LinkedHashMap.class))).thenReturn(43101);
        assertThrows(NotificationSkipException.class, () -> gateway.send(command()));
    }

    @Test
    void missingOpenidSkips() {
        when(contacts.openid(9001L, "wxa111")).thenReturn(null);
        assertThrows(NotificationSkipException.class, () -> gateway.send(command()));
    }

    @Test
    void tenantWithoutSiteSkips() {
        NotificationSendCommand otherTenant = new NotificationSendCommand("tenant-x", 1L, 9001L,
            "ORDER_SHIPPED", "订单已发货", "订单已发货，订单号 NO-1", "NO-1", "WECHAT_SUBSCRIBE");
        assertThrows(NotificationSkipException.class, () -> gateway.send(otherTenant));
    }

    @Test
    void channelErrorsRetryThroughTheDispatcher() {
        when(contacts.openid(9001L, "wxa111")).thenReturn("oX-openid-1");
        when(client.sendSubscribe(any(ConsumerProperties.Site.class), anyString(), anyString(), anyString(),
            anyString(), any(LinkedHashMap.class))).thenReturn(-1);
        IllegalStateException failure = assertThrows(IllegalStateException.class, () -> gateway.send(command()));
        assertTrue(failure.getMessage().contains("errcode"));
    }

    private NotificationSendCommand command() {
        return new NotificationSendCommand("tenant-a", 1L, 9001L, "ORDER_SHIPPED",
            "订单已发货", "订单已发货，订单号 NO-1", "NO-1", "WECHAT_SUBSCRIBE");
    }
}
