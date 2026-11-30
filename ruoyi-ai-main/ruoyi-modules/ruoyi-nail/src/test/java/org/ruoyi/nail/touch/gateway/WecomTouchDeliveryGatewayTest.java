package org.ruoyi.nail.touch.gateway;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.nail.reception.channel.ChannelOutboundMessage;
import org.ruoyi.nail.reception.channel.SendResult;
import org.ruoyi.nail.reception.channel.wecom.WecomChannelAdapter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class WecomTouchDeliveryGatewayTest {

    @Mock
    private WecomChannelAdapter adapter;
    @Captor
    private ArgumentCaptor<ChannelOutboundMessage> outboundCaptor;

    private WecomTouchDeliveryGateway gateway;

    @BeforeEach
    void setUp() {
        gateway = new WecomTouchDeliveryGateway(adapter);
    }

    @Test
    void supportsOnlyWecomChannel() {
        assertTrue(gateway.supports("WECOM"));
        assertTrue(gateway.supports("wecom"));
        assertFalse(gateway.supports("MOCK"));
    }

    @Test
    void deliverSendsTextWithExternalUserIdAndIdempotencyKey() {
        when(adapter.send(any())).thenReturn(SendResult.sent("kf-out-9"));
        TouchDeliveryCommand command = new TouchDeliveryCommand(100L, "tenant-a", "appointment:9:24h",
            11L, "WECOM", "APPOINTMENT_24H",
            "{\"appointmentId\":9,\"customerId\":11,\"externalUserId\":\"wo-customer-1\"}");

        gateway.deliver(command);

        verify(adapter).send(outboundCaptor.capture());
        ChannelOutboundMessage outbound = outboundCaptor.getValue();
        assertEquals("wo-customer-1", outbound.externalUserId());
        assertEquals("appointment:9:24h", outbound.idempotencyKey());
        assertEquals("tenant-a", outbound.tenantId());
        assertTrue(outbound.content().contains("24 小时"));
    }

    @Test
    void refillReminderCarriesRefillCopy() {
        when(adapter.send(any())).thenReturn(SendResult.sent("kf-out-10"));
        TouchDeliveryCommand command = new TouchDeliveryCommand(101L, "tenant-a", "appointment:9:refill",
            11L, "WECOM", "REFILL_REMINDER", "{\"externalUserId\":\"wo-customer-1\"}");

        gateway.deliver(command);

        verify(adapter).send(outboundCaptor.capture());
        assertTrue(outboundCaptor.getValue().content().contains("补甲"));
    }

    @Test
    void missingExternalUserIdOrFailedSendThrowsForRetry() {
        TouchDeliveryCommand missingUser = new TouchDeliveryCommand(102L, "tenant-a", "k1",
            11L, "WECOM", "APPOINTMENT_2H", "{\"customerId\":11}");
        assertThrows(IllegalStateException.class, () -> gateway.deliver(missingUser));

        when(adapter.send(any())).thenReturn(SendResult.failed("wecom send_msg errcode=40058"));
        TouchDeliveryCommand failing = new TouchDeliveryCommand(103L, "tenant-a", "k2",
            11L, "WECOM", "APPOINTMENT_2H", "{\"externalUserId\":\"wo-customer-1\"}");
        IllegalStateException failure = assertThrows(IllegalStateException.class, () -> gateway.deliver(failing));
        assertTrue(failure.getMessage().contains("40058"));
    }

    @Test
    void invalidPayloadJsonIsRejected() {
        TouchDeliveryCommand invalid = new TouchDeliveryCommand(104L, "tenant-a", "k3",
            11L, "WECOM", "APPOINTMENT_2H", "{not-json");
        assertThrows(IllegalStateException.class, () -> gateway.deliver(invalid));
    }
}
