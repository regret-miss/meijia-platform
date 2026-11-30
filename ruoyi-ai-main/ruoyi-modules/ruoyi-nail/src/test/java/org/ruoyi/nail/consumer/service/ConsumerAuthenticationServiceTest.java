package org.ruoyi.nail.consumer.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.nail.consumer.config.ConsumerProperties;
import org.ruoyi.nail.consumer.domain.ConsumerAccount;
import org.ruoyi.nail.consumer.domain.VerifiedIdentity;
import org.ruoyi.nail.consumer.provider.WechatIdentityGateway;
import org.ruoyi.nail.consumer.security.*;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.ruoyi.nail.consumer.service.ConsumerAuthAuditService.Action;
import static org.ruoyi.nail.consumer.service.ConsumerAuthAuditService.Method;

@Tag("dev")
class ConsumerAuthenticationServiceTest {
    private final ConsumerSiteResolver sites = mock(ConsumerSiteResolver.class);
    private final ConsumerSessions sessions = mock(ConsumerSessions.class);
    private final ConsumerIdentityService identities = mock(ConsumerIdentityService.class);
    private final ConsumerSmsService sms = mock(ConsumerSmsService.class);
    private final WechatIdentityGateway wechat = mock(WechatIdentityGateway.class);
    private final ConsumerAuthAuditService audit = mock(ConsumerAuthAuditService.class);
    private final ConsumerAuthenticationService service = new ConsumerAuthenticationService(sites, sessions, identities, sms, wechat, audit);
    private final ConsumerAuthenticationService.Trace trace = new ConsumerAuthenticationService.Trace("auth-request-000001", "network-hmac");
    private final ConsumerPrincipal principal = new ConsumerPrincipal(7L, "tenant-a", "h5");

    @BeforeEach void site() {
        var site = new ConsumerProperties.Site(); site.setTenantId("tenant-a");
        when(sites.require("h5")).thenReturn(site);
    }

    @Test void rejectedCodeIsAuditedWithoutAssigningAnAccountOrCreatingASession() {
        var failure = new NailBusinessException(NailErrorCode.CONSUMER_VERIFICATION_FAILED);
        when(sms.verify("13800000001", "123456", ConsumerSmsService.Scene.LOGIN, "h5", null)).thenThrow(failure);
        assertSame(failure, assertThrows(NailBusinessException.class, () -> service.loginSms("h5", "13800000001", "123456", trace)));
        verify(audit).append(null, "tenant-a", Action.SESSION_LOGIN, Method.PHONE, trace.requestId(), trace.networkHash(), failure);
        verifyNoInteractions(identities, sessions);
    }

    @Test void tokenIsRevokedWhenSuccessfulLoginCannotBeAudited() {
        var proof = new VerifiedIdentity(VerifiedIdentity.Type.PHONE, "CN", "13800000001");
        when(sms.verify(anyString(), anyString(), eq(ConsumerSmsService.Scene.LOGIN), eq("h5"), isNull())).thenReturn(proof);
        var account = new ConsumerAccount(); account.setId(7L);
        when(identities.login("tenant-a", List.of(proof), trace.requestId(), trace.networkHash())).thenReturn(account);
        when(sessions.login(7L, "h5", 0)).thenReturn(new ConsumerSessions.SessionToken("7", "X-Nail-Token", "secret", 7200));
        var failure = new IllegalStateException("audit unavailable");
        doThrow(failure).when(audit).append(7L, "tenant-a", Action.SESSION_LOGIN, Method.PHONE, trace.requestId(), trace.networkHash(), null);
        assertSame(failure, assertThrows(IllegalStateException.class, () -> service.loginSms("h5", "13800000001", "123456", trace)));
        verify(sessions).logout();
    }

    @Test void bindingConflictIsAuditedForAuthenticatedOwnerAndDoesNotMergeAccounts() {
        var proof = new VerifiedIdentity(VerifiedIdentity.Type.PHONE, "CN", "13800000002");
        when(sms.verify("13800000002", "123456", ConsumerSmsService.Scene.BIND, "h5", 7L)).thenReturn(proof);
        var failure = new NailBusinessException(NailErrorCode.CONSUMER_IDENTITY_CONFLICT);
        when(identities.bind(principal, List.of(proof), trace.requestId(), trace.networkHash())).thenThrow(failure);
        assertThrows(NailBusinessException.class, () -> service.bindPhone(principal, "13800000002", "123456", trace));
        verify(audit).append(7L, "tenant-a", Action.BIND, Method.PHONE, trace.requestId(), trace.networkHash(), failure);
        verifyNoInteractions(sessions);
    }

    @Test void logoutAuditOccursAfterActualRevocation() {
        service.logout(principal, trace);
        var order = inOrder(sessions, audit);
        order.verify(sessions).logout();
        order.verify(audit).append(7L, "tenant-a", Action.LOGOUT, Method.SESSION, trace.requestId(), trace.networkHash(), null);
    }

    @Test void refreshedTokenIsRevokedIfItsAuditFails() {
        when(sessions.refresh()).thenReturn(new ConsumerSessions.SessionToken("7", "X-Nail-Token", "new-secret", 7200));
        doThrow(new IllegalStateException("audit unavailable")).when(audit)
            .append(7L, "tenant-a", Action.REFRESH, Method.SESSION, trace.requestId(), trace.networkHash(), null);
        assertThrows(IllegalStateException.class, () -> service.refresh(principal, trace));
        verify(sessions).logout();
    }

    @Test void invalidSiteCannotBeUsedAsAnAuditTenant() {
        var failure = new NailBusinessException(NailErrorCode.CONSUMER_SITE_INVALID);
        when(sites.require("forged-tenant")).thenThrow(failure);
        assertThrows(NailBusinessException.class, () -> service.sendLoginCode("forged-tenant", "13800000001", trace));
        verify(audit).append(null, null, Action.SITE_REJECTED, Method.SESSION, trace.requestId(), trace.networkHash(), failure);
        verifyNoInteractions(sms, identities, sessions);
    }
}
