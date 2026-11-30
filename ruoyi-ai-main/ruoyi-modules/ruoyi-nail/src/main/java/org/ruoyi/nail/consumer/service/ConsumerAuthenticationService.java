package org.ruoyi.nail.consumer.service;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.consumer.config.ConsumerProperties;
import org.ruoyi.nail.consumer.domain.ConsumerAccount;
import org.ruoyi.nail.consumer.domain.VerifiedIdentity;
import org.ruoyi.nail.consumer.provider.WechatIdentityGateway;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.security.ConsumerSessions;
import org.ruoyi.nail.consumer.security.ConsumerSiteResolver;
import java.util.List;
import java.util.function.Supplier;
import static org.ruoyi.nail.consumer.service.ConsumerAuthAuditService.Action;
import static org.ruoyi.nail.consumer.service.ConsumerAuthAuditService.Method;

/** Coordinates verified identities, sessions and durable evidence; controllers only handle HTTP DTOs. */
@RequiredArgsConstructor
public class ConsumerAuthenticationService {
    private final ConsumerSiteResolver sites;
    private final ConsumerSessions sessions;
    private final ConsumerIdentityService identities;
    private final ConsumerSmsService sms;
    private final WechatIdentityGateway wechat;
    private final ConsumerAuthAuditService audit;

    public record Trace(String requestId, String networkHash) { }

    public ConsumerSessions.SessionToken loginWechat(String siteKey, String code, Trace trace) {
        var site = site(siteKey, trace);
        return login(siteKey, site.getTenantId(), Method.WECHAT, trace, () -> wechat.exchange(site, code));
    }

    public ConsumerSessions.SessionToken loginSms(String siteKey, String phone, String code, Trace trace) {
        var site = site(siteKey, trace);
        return login(siteKey, site.getTenantId(), Method.PHONE, trace,
            () -> List.of(sms.verify(phone, code, ConsumerSmsService.Scene.LOGIN, siteKey, null)));
    }

    /** 返回 dev 回显通道下的验证码原文；真实通道返回 null，调用方只在非 null 时回显。 */
    public String sendLoginCode(String siteKey, String phone, Trace trace) {
        var site = site(siteKey, trace);
        return perform(null, site.getTenantId(), Action.SMS_SEND, Method.PHONE, trace,
            () -> sms.send(phone, ConsumerSmsService.Scene.LOGIN, siteKey, null, trace.networkHash()));
    }

    public void sendBindingCode(ConsumerPrincipal principal, String phone, Trace trace) {
        perform(principal.consumerId(), principal.tenantId(), Action.BIND_SMS_SEND, Method.PHONE, trace, () -> {
            sms.send(phone, ConsumerSmsService.Scene.BIND, principal.siteKey(), principal.consumerId(), trace.networkHash()); return null;
        });
    }

    public ConsumerAccount bindPhone(ConsumerPrincipal principal, String phone, String code, Trace trace) {
        return perform(principal.consumerId(), principal.tenantId(), Action.BIND, Method.PHONE, trace, () -> {
            var proof = sms.verify(phone, code, ConsumerSmsService.Scene.BIND, principal.siteKey(), principal.consumerId());
            return identities.bind(principal, List.of(proof), trace.requestId(), trace.networkHash());
        });
    }

    public ConsumerAccount bindWechat(ConsumerPrincipal principal, String siteKey, String code, Trace trace) {
        return perform(principal.consumerId(), principal.tenantId(), Action.BIND, Method.WECHAT, trace, () -> {
            var proofs = wechat.exchange(sites.require(siteKey), code);
            return identities.bind(principal, proofs, trace.requestId(), trace.networkHash());
        });
    }

    public ConsumerSessions.SessionToken refresh(ConsumerPrincipal principal, Trace trace) {
        var token = perform(principal.consumerId(), principal.tenantId(), Action.REFRESH, Method.SESSION, trace, sessions::refresh);
        return token;
    }

    public void logout(ConsumerPrincipal principal, Trace trace) {
        perform(principal.consumerId(), principal.tenantId(), Action.LOGOUT, Method.SESSION, trace, () -> { sessions.logout(); return null; });
    }

    private ConsumerSessions.SessionToken login(String siteKey, String tenantId, Method method, Trace trace,
                                               Supplier<List<VerifiedIdentity>> proof) {
        Long owner = null;
        boolean issued = false;
        try {
            var account = identities.login(tenantId, proof.get(), trace.requestId(), trace.networkHash());
            owner = account.getId();
            var token = sessions.login(owner, siteKey, account.getSessionEpoch());
            issued = true;
            audit.append(owner, tenantId, Action.SESSION_LOGIN, method, trace.requestId(), trace.networkHash(), null);
            return token;
        } catch (RuntimeException failure) {
            // Do not leave a newly issued token live if its final audit could not be committed.
            if (issued) revokeAfterFailure(failure);
            failed(owner, tenantId, Action.SESSION_LOGIN, method, trace, failure);
            throw failure;
        }
    }

    private <T> T perform(Long owner, String tenantId, Action action, Method method, Trace trace, Supplier<T> operation) {
        boolean completed = false;
        try {
            T result = operation.get();
            completed = true;
            audit.append(owner, tenantId, action, method, trace.requestId(), trace.networkHash(), null);
            return result;
        } catch (RuntimeException failure) {
            if (completed && action == Action.REFRESH) revokeAfterFailure(failure);
            failed(owner, tenantId, action, method, trace, failure);
            throw failure;
        }
    }

    private ConsumerProperties.Site site(String siteKey, Trace trace) {
        try { return sites.require(siteKey); }
        catch (RuntimeException failure) {
            failed(null, null, Action.SITE_REJECTED, Method.SESSION, trace, failure);
            throw failure;
        }
    }

    private void revokeAfterFailure(RuntimeException failure) {
        try { sessions.logout(); } catch (RuntimeException cleanup) { failure.addSuppressed(cleanup); }
    }

    private void failed(Long owner, String tenantId, Action action, Method method, Trace trace, RuntimeException failure) {
        try { audit.append(owner, tenantId, action, method, trace.requestId(), trace.networkHash(), failure); }
        catch (RuntimeException auditFailure) { failure.addSuppressed(auditFailure); }
    }
}
