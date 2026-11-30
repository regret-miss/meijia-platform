package org.ruoyi.nail.consumer.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.nail.consumer.domain.*;
import org.ruoyi.nail.consumer.mapper.ConsumerIdentityMapper;
import org.ruoyi.nail.consumer.security.ConsumerDataCipher;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

@Tag("dev")
class ConsumerIdentityServiceTest {
    private ConsumerIdentityMapper mapper;
    private ConsumerIdentityService service;
    private final Map<String, ConsumerIdentity> identities = new HashMap<>();
    private final Map<Long, ConsumerAccount> accounts = new HashMap<>();

    @BeforeEach void setUp() {
        mapper = mock(ConsumerIdentityMapper.class);
        byte[] key = new byte[32]; Arrays.fill(key, (byte) 4);
        service = new ConsumerIdentityService(mapper, new ConsumerDataCipher(
            Base64.getEncoder().encodeToString(key), Base64.getEncoder().encodeToString(new byte[32])));
        when(mapper.activeTenant("tenant-a")).thenReturn(1);
        when(mapper.activeTenant("tenant-b")).thenReturn(1);
        when(mapper.reserve(any())).thenAnswer(call -> {
            ConsumerIdentity identity = call.getArgument(0);
            identities.putIfAbsent(identity.getExternalHash(), identity);
            return 1;
        });
        when(mapper.lockIdentity(anyString())).thenAnswer(call -> identities.get(call.getArgument(0)));
        when(mapper.insertConsumer(any())).thenAnswer(call -> {
            ConsumerAccount account = call.getArgument(0); accounts.put(account.getId(), account); return 1;
        });
        when(mapper.bind(anyLong(), anyLong())).thenAnswer(call -> {
            identities.values().stream().filter(i -> i.getId().equals(call.getArgument(0)))
                .forEach(i -> i.setConsumerId(call.getArgument(1))); return 1;
        });
        when(mapper.lockConsumer(anyLong())).thenAnswer(call -> accounts.get(call.getArgument(0)));
    }

    @Test void repeatedIdentityAcrossSitesUsesOneAccountAndEncryptedExternalId() {
        var proof = phone("13800000001");
        var first = service.login("tenant-a", List.of(proof), "request-000000001", "network");
        var second = service.login("tenant-b", List.of(proof), "request-000000002", "network");
        assertEquals(first.getId(), second.getId());
        verify(mapper, times(1)).insertConsumer(any());
        verify(mapper).joinTenant(first.getId(), "tenant-b");
        assertFalse(identities.values().iterator().next().getExternalCipher().contains("13800000001"));
    }

    @Test void explicitPhoneBindingMakesSubsequentSmsLoginResolveToWechatAccount() {
        var wechat = new VerifiedIdentity(VerifiedIdentity.Type.WECHAT_OPENID, "wx-app", "verified-openid");
        var first = service.login("tenant-a", List.of(wechat), "request-000000001", "network");
        service.bind(new org.ruoyi.nail.consumer.security.ConsumerPrincipal(first.getId(), "tenant-a", "h5"), List.of(phone("13800000001")), "request-000000002", "network");
        assertEquals(first.getId(), service.login("tenant-b", List.of(phone("13800000001")), "request-000000003", "network").getId());
        verify(mapper, times(1)).insertConsumer(any());
    }

    @Test void refusesToMergeTwoExistingAccounts() {
        var first = service.login("tenant-a", List.of(phone("13800000001")), "request-000000001", "network");
        var second = service.login("tenant-a", List.of(phone("13800000002")), "request-000000002", "network");
        var error = assertThrows(NailBusinessException.class, () -> service.bind(new org.ruoyi.nail.consumer.security.ConsumerPrincipal(first.getId(), "tenant-a", "h5"),
            List.of(phone("13800000002")), "request-000000003", "network"));
        assertEquals(NailErrorCode.CONSUMER_IDENTITY_CONFLICT, error.getErrorCode());
        assertEquals(second.getId(), service.login("tenant-a", List.of(phone("13800000002")), "request-000000004", "network").getId());
    }

    @Test void unionIdReusesConsumerAcrossTwoWeChatApps() {
        var union = new VerifiedIdentity(VerifiedIdentity.Type.WECHAT_UNIONID, "open-platform", "union-1");
        var first = service.login("tenant-a", List.of(union,
            new VerifiedIdentity(VerifiedIdentity.Type.WECHAT_OPENID, "app-a", "openid-a")), "request-000000001", "network");
        var second = service.login("tenant-b", List.of(union,
            new VerifiedIdentity(VerifiedIdentity.Type.WECHAT_OPENID, "app-b", "openid-b")), "request-000000002", "network");
        assertEquals(first.getId(), second.getId());
    }

    @Test void disabledAccountCannotLoginOrBindNewIdentity() {
        var first = service.login("tenant-a", List.of(phone("13800000001")), "request-000000001", "network");
        first.setStatus("DISABLED");
        assertEquals(NailErrorCode.CONSUMER_NOT_FOUND, assertThrows(NailBusinessException.class,
            () -> service.login("tenant-a", List.of(phone("13800000001")), "request-000000002", "network")).getErrorCode());
    }

    @Test void unavailableTenantDoesNotReserveAnIdentity() {
        assertThrows(NailBusinessException.class,
            () -> service.login("disabled", List.of(phone("13800000001")), "request-000000001", "network"));
        verify(mapper, never()).reserve(any());
    }

    private static VerifiedIdentity phone(String phone) { return new VerifiedIdentity(VerifiedIdentity.Type.PHONE, "CN", phone); }
}
