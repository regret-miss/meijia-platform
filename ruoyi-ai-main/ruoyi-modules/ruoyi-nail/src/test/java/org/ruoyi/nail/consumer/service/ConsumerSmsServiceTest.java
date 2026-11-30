package org.ruoyi.nail.consumer.service;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.ruoyi.nail.consumer.provider.SmsCodeSender;
import org.ruoyi.nail.consumer.provider.VerificationCodeStore;
import org.ruoyi.nail.consumer.security.ConsumerDataCipher;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

@Tag("dev")
class ConsumerSmsServiceTest {
    private final VerificationCodeStore store = mock(VerificationCodeStore.class);
    private final SmsCodeSender sender = mock(SmsCodeSender.class);
    private final ConsumerSmsService service = new ConsumerSmsService(store, sender, cipher());

    @Test void codeIsSingleUseAndBoundToSiteSceneAndCurrentConsumer() {
        Map<String, String> challenges = new HashMap<>();
        doAnswer(call -> { challenges.put(call.getArgument(0), call.getArgument(1)); return null; }).when(store).put(anyString(), anyString());
        when(store.consume(anyString(), anyString())).thenAnswer(call -> challenges.remove(call.getArgument(0), call.getArgument(1)));
        service.send("13800000001", ConsumerSmsService.Scene.BIND, "mini", 7L, "network");
        var code = ArgumentCaptor.forClass(String.class);
        verify(sender).send(eq("13800000001"), code.capture());
        assertTrue(code.getValue().matches("[0-9]{6}"));
        assertThrows(NailBusinessException.class, () -> service.verify("13800000001", code.getValue(), ConsumerSmsService.Scene.LOGIN, "mini", null));
        assertThrows(NailBusinessException.class, () -> service.verify("13800000001", code.getValue(), ConsumerSmsService.Scene.MERGE, "mini", 7L));
        assertThrows(NailBusinessException.class, () -> service.verify("13800000001", code.getValue(), ConsumerSmsService.Scene.BIND, "mini", 8L));
        assertThrows(NailBusinessException.class, () -> service.verify("13800000001", code.getValue(), ConsumerSmsService.Scene.BIND, "h5", 7L));
        assertEquals("13800000001", service.verify("13800000001", code.getValue(), ConsumerSmsService.Scene.BIND, "mini", 7L).externalId());
        assertThrows(NailBusinessException.class, () -> service.verify("13800000001", code.getValue(), ConsumerSmsService.Scene.BIND, "mini", 7L));
    }

    @Test void failedDeliveryRevokesPendingChallenge() {
        doThrow(new IllegalStateException("unavailable")).when(sender).send(anyString(), anyString());
        assertThrows(IllegalStateException.class, () -> service.send("13800000001", ConsumerSmsService.Scene.LOGIN, "h5", null, "network"));
        var key = ArgumentCaptor.forClass(String.class);
        verify(store).put(key.capture(), anyString());
        verify(store).delete(key.getValue());
        assertFalse(key.getValue().contains("13800000001"));
    }

    @Test void rateLimitedSendNeverCallsProvider() {
        doThrow(new IllegalStateException("rate limit")).when(store).checkSendRate(anyString(), anyString());
        assertThrows(IllegalStateException.class, () -> service.send("13800000001", ConsumerSmsService.Scene.LOGIN, "h5", null, "network"));
        verifyNoInteractions(sender);
    }

    private static ConsumerDataCipher cipher() {
        byte[] key = new byte[32]; Arrays.fill(key, (byte) 4);
        return new ConsumerDataCipher(Base64.getEncoder().encodeToString(key), Base64.getEncoder().encodeToString(new byte[32]));
    }
}
