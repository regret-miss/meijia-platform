package org.ruoyi.nail.consumer.merge;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.consumer.provider.WechatIdentityGateway;
import org.ruoyi.nail.consumer.security.ConsumerDataCipher;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.security.ConsumerSiteResolver;
import org.ruoyi.nail.consumer.service.ConsumerAuthAuditService;
import org.ruoyi.nail.consumer.service.ConsumerAuthenticationService.Trace;
import org.ruoyi.nail.consumer.service.ConsumerSmsService;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import java.util.List;
import java.util.function.Supplier;

/** External verification finishes before the database proof transaction; failure evidence is separately committed. */
@RequiredArgsConstructor
public class ConsumerMergeVerificationService {
    private final ConsumerSmsService sms;
    private final WechatIdentityGateway wechat;
    private final ConsumerSiteResolver sites;
    private final ConsumerMergeProofService proofs;
    private final ConsumerDataCipher cipher;
    private final ConsumerAuthAuditService audit;

    public void sendSms(ConsumerPrincipal principal, String phone, Trace trace) {
        audited(principal, ConsumerAuthAuditService.Action.MERGE_SMS_SEND, ConsumerAuthAuditService.Method.PHONE, trace, () -> {
            sms.send(phone, ConsumerSmsService.Scene.MERGE, principal.siteKey(), principal.consumerId(), trace.networkHash());
            audit.append(principal.consumerId(), principal.tenantId(), ConsumerAuthAuditService.Action.MERGE_SMS_SEND,
                ConsumerAuthAuditService.Method.PHONE, trace.requestId(), trace.networkHash(), null);
            return null;
        });
    }

    public ConsumerMergeProofService.Ticket verifySms(ConsumerPrincipal principal, String phone, String code, Trace trace) {
        return audited(principal, ConsumerAuthAuditService.Action.MERGE_PROOF, ConsumerAuthAuditService.Method.PHONE, trace, () -> {
            String hash = cipher.fingerprint("merge-sms-command", phone, code);
            var previous = proofs.replay(principal, "PHONE", trace.requestId(), hash);
            if (previous != null) return previous;
            var verified = sms.verify(phone, code, ConsumerSmsService.Scene.MERGE, principal.siteKey(), principal.consumerId());
            return proofs.issue(principal, "PHONE", List.of(verified), trace.requestId(), hash, trace.networkHash());
        });
    }

    public ConsumerMergeProofService.Ticket verifyWechat(ConsumerPrincipal principal, String siteKey, String code, Trace trace) {
        return audited(principal, ConsumerAuthAuditService.Action.MERGE_PROOF, ConsumerAuthAuditService.Method.WECHAT, trace, () -> {
            var site = sites.require(siteKey);
            if (!principal.tenantId().equals(site.getTenantId())) throw new NailBusinessException(NailErrorCode.CONSUMER_SITE_INVALID);
            String hash = cipher.fingerprint("merge-wechat-command", siteKey, code);
            var previous = proofs.replay(principal, "WECHAT", trace.requestId(), hash);
            if (previous != null) return previous;
            return proofs.issue(principal, "WECHAT", wechat.exchange(site, code), trace.requestId(), hash, trace.networkHash());
        });
    }

    private <T> T audited(ConsumerPrincipal principal, ConsumerAuthAuditService.Action action, ConsumerAuthAuditService.Method method,
                           Trace trace, Supplier<T> operation) {
        try { return operation.get(); }
        catch (RuntimeException failure) {
            try { audit.append(principal.consumerId(), principal.tenantId(), action, method, trace.requestId(), trace.networkHash(), failure); }
            catch (RuntimeException auditFailure) { failure.addSuppressed(auditFailure); }
            throw failure;
        }
    }
}
