package org.ruoyi.nail.consumer.service;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.ruoyi.nail.consumer.config.ConsumerProperties;
import org.ruoyi.nail.consumer.domain.VerifiedIdentity;
import org.ruoyi.nail.consumer.merge.ConsumerMergeProofService;
import org.ruoyi.nail.consumer.merge.ConsumerMergeVerificationService;
import org.ruoyi.nail.consumer.provider.WechatIdentityGateway;
import org.ruoyi.nail.consumer.security.ConsumerDataCipher;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.security.ConsumerSiteResolver;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@Tag("dev")
class ConsumerMergeVerificationServiceTest {
    private final ConsumerSmsService sms = mock(ConsumerSmsService.class);
    private final WechatIdentityGateway wechat = mock(WechatIdentityGateway.class);
    private final ConsumerSiteResolver sites = mock(ConsumerSiteResolver.class);
    private final ConsumerMergeProofService proofs = mock(ConsumerMergeProofService.class);
    private final ConsumerAuthAuditService audit = mock(ConsumerAuthAuditService.class);
    private final ConsumerPrincipal principal = new ConsumerPrincipal(1L, "tenant-a", "h5");
    private final ConsumerAuthenticationService.Trace trace = new ConsumerAuthenticationService.Trace("merge-verify-request1", "network");
    private final ConsumerDataCipher cipher = new ConsumerDataCipher(Base64.getEncoder().encodeToString(new byte[32]),
        Base64.getEncoder().encodeToString("01234567890123456789012345678901".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    private final ConsumerMergeVerificationService verification = new ConsumerMergeVerificationService(sms, wechat, sites, proofs, cipher, audit);

    @Test void smsUsesDistinctSceneAndReceiptReplayDoesNotConsumeAnotherCode() {
        var proof = new VerifiedIdentity(VerifiedIdentity.Type.PHONE, "CN", "13800000001");
        var ticket = new ConsumerMergeProofService.Ticket("a".repeat(43), true, Instant.now().plusSeconds(600));
        when(sms.verify("13800000001", "123456", ConsumerSmsService.Scene.MERGE, "h5", 1L)).thenReturn(proof);
        when(proofs.issue(eq(principal), eq("PHONE"), eq(List.of(proof)), eq(trace.requestId()), anyString(), eq("network"))).thenReturn(ticket);
        assertEquals(ticket, verification.verifySms(principal, "13800000001", "123456", trace));
        var fingerprint = ArgumentCaptor.forClass(String.class);
        verify(proofs).issue(eq(principal), eq("PHONE"), eq(List.of(proof)), eq(trace.requestId()), fingerprint.capture(), eq("network"));
        assertTrue(fingerprint.getValue().matches("[a-f0-9]{64}"));
        when(proofs.replay(principal, "PHONE", trace.requestId(), fingerprint.getValue())).thenReturn(ticket);
        assertEquals(ticket, verification.verifySms(principal, "13800000001", "123456", trace));
        verify(sms, times(1)).verify(anyString(), anyString(), any(), anyString(), anyLong());
    }

    @Test void wechatUsesServerSiteAndPassesBothVerifiedIdentities() {
        var site = new ConsumerProperties.Site(); site.setTenantId("tenant-a"); site.setAppId("server-app");
        when(sites.require("mini")).thenReturn(site);
        var verified = List.of(new VerifiedIdentity(VerifiedIdentity.Type.WECHAT_OPENID, "server-app", "verified-open"),
            new VerifiedIdentity(VerifiedIdentity.Type.WECHAT_UNIONID, "platform", "verified-union"));
        when(wechat.exchange(site, "provider-code")).thenReturn(verified);
        verification.verifyWechat(principal, "mini", "provider-code", trace);
        verify(proofs).issue(eq(principal), eq("WECHAT"), eq(verified), eq(trace.requestId()), anyString(), eq("network"));
    }

    @Test void foreignWechatSiteIsRejectedBeforeCallingProvider() {
        var site = new ConsumerProperties.Site(); site.setTenantId("tenant-b"); when(sites.require("foreign")).thenReturn(site);
        assertThrows(NailBusinessException.class, () -> verification.verifyWechat(principal, "foreign", "code", trace));
        verifyNoInteractions(wechat, proofs);
        verify(audit).append(eq(1L), eq("tenant-a"), eq(ConsumerAuthAuditService.Action.MERGE_PROOF), eq(ConsumerAuthAuditService.Method.WECHAT),
            eq(trace.requestId()), eq("network"), any(NailBusinessException.class));
    }

    @Test void failedSmsProofIsAuditedAndNeverIssuesTicket() {
        var rejected = new NailBusinessException(NailErrorCode.CONSUMER_VERIFICATION_FAILED);
        when(sms.verify(anyString(), anyString(), any(), anyString(), anyLong())).thenThrow(rejected);
        assertSame(rejected, assertThrows(NailBusinessException.class, () -> verification.verifySms(principal, "13800000001", "123456", trace)));
        verify(proofs, never()).issue(any(), anyString(), anyList(), anyString(), anyString(), anyString());
        verify(audit).append(1L, "tenant-a", ConsumerAuthAuditService.Action.MERGE_PROOF, ConsumerAuthAuditService.Method.PHONE, trace.requestId(), "network", rejected);
    }
}
