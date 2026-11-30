package org.ruoyi.nail.consumer.service;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.ruoyi.nail.consumer.domain.VerifiedIdentity;
import org.ruoyi.nail.consumer.domain.AgreementType;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.IntStream;
import static org.junit.jupiter.api.Assertions.*;

@Tag("dev")
@EnabledIfSystemProperty(named = "nail.test.mysql", matches = "true")
class ConsumerIdentityMySqlTest extends ConsumerMySqlTestSupport {
    @Test void failureAuditSurvivesOuterRollbackAndDoesNotStoreExceptionText() {
        var transaction = new org.springframework.transaction.support.TransactionTemplate(
            context.getBean(org.springframework.transaction.PlatformTransactionManager.class));
        transaction.executeWithoutResult(status -> {
            context.getBean(ConsumerAuthAuditService.class).append(null, null, ConsumerAuthAuditService.Action.SITE_REJECTED,
                ConsumerAuthAuditService.Method.SESSION, "audit-failure-0001", "network-hmac",
                new IllegalStateException("sensitive-provider-response"));
            status.setRollbackOnly();
        });
        assertEquals(1, count("nail_consumer_login_log"));
        assertEquals("INTERNAL_ERROR", jdbc.queryForObject("SELECT outcome_code FROM nail_consumer_login_log", String.class));
        assertNull(jdbc.queryForObject("SELECT consumer_id FROM nail_consumer_login_log", Long.class));
    }

    @Test void concurrentFirstLoginsCreateOneIdentityOneConsumerAndNoOrphans() throws Exception {
        var executor = Executors.newFixedThreadPool(8);
        try {
            var tasks = IntStream.range(0, 16).<Callable<Long>>mapToObj(i -> () -> service.login(
                i % 2 == 0 ? "tenant-a" : "tenant-b", List.of(phone("13800000001")), "request-" + i, "network").getId()).toList();
            Set<Long> owners = new HashSet<>();
            for (var result : executor.invokeAll(tasks)) owners.add(result.get(15, TimeUnit.SECONDS));
            assertEquals(1, owners.size());
            assertEquals(1, count("nail_consumer"));
            assertEquals(1, count("nail_consumer_identity"));
            assertEquals(2, count("nail_consumer_tenant"));
            assertEquals(16, count("nail_consumer_login_log"));
        } finally { executor.shutdownNow(); }
    }

    @Test void conflictingBindingRollsBackNewProofAndPreservesBothAccounts() {
        var a = service.login("tenant-a", List.of(phone("13800000001")), "request-first-1", "network");
        var b = service.login("tenant-a", List.of(phone("13800000002")), "request-first-2", "network");
        var newProof = new VerifiedIdentity(VerifiedIdentity.Type.WECHAT_OPENID, "app", "new-unbound-identity");
        assertThrows(NailBusinessException.class, () -> service.bind(new ConsumerPrincipal(a.getId(), "tenant-a", "h5"),
            List.of(phone("13800000002"), newProof), "request-conflict", "network"));
        assertEquals(2, count("nail_consumer_identity"));
        assertEquals(2, count("nail_consumer"));
        assertEquals(b.getId(), service.login("tenant-a", List.of(phone("13800000002")), "request-after", "network").getId());
    }

    @Test void failedAuditRollsBackConsumerIdentityAndMembershipTogether() {
        // NOT NULL audit constraint represents a failure at the last write in the transaction.
        assertThrows(RuntimeException.class, () -> service.login("tenant-a", List.of(phone("13800000001")), null, "network"));
        assertEquals(0, count("nail_consumer"));
        assertEquals(0, count("nail_consumer_identity"));
        assertEquals(0, count("nail_consumer_tenant"));
    }

    @Test void consentIsIdempotentVersionedAndWithdrawalTakesEffectImmediately() {
        var account = service.login("tenant-a", List.of(phone("13800000001")), "request-login-0001", "network");
        var principal = new ConsumerPrincipal(account.getId(), "tenant-a", "h5");
        var agreements = context.getBean(ConsumerAgreementService.class);
        var consents = context.getBean(ConsumerConsentService.class);
        var evidence = new ConsumerConsentService.Evidence("127.0.0.1", "test-client");
        var v1 = agreements.publish(AgreementType.HAND_PHOTO, "v1", "照片处理", "仅用于定制审核", 1L);
        assertThrows(NailBusinessException.class, () -> consents.requirePhotoConsent(account.getId()));
        var accepted = consents.accept(principal, AgreementType.HAND_PHOTO, v1.getId(), "request-consent-001", evidence);
        assertEquals(accepted, consents.accept(principal, AgreementType.HAND_PHOTO, v1.getId(), "request-consent-001", evidence));
        assertEquals(1, count("nail_consumer_consent"));
        consents.requirePhotoConsent(account.getId());
        assertFalse(consents.states(account.getId()).stream().filter(s -> s.type() == AgreementType.MARKETING).findFirst().orElseThrow().accepted());
        consents.withdraw(principal, AgreementType.HAND_PHOTO, "request-withdraw-001", evidence);
        assertThrows(NailBusinessException.class, () -> consents.requirePhotoConsent(account.getId()));
        // Replaying an old accepted request must not undo a newer withdrawal.
        consents.accept(principal, AgreementType.HAND_PHOTO, v1.getId(), "request-consent-001", evidence);
        assertThrows(NailBusinessException.class, () -> consents.requirePhotoConsent(account.getId()));
        agreements.publish(AgreementType.HAND_PHOTO, "v2", "新照片处理", "更新的保留规则", 1L);
        assertThrows(NailBusinessException.class, () -> consents.accept(principal, AgreementType.HAND_PHOTO, v1.getId(), "request-consent-002", evidence));
        assertEquals(2, count("nail_consumer_consent"));
    }

    @Test void consentRequestIdCannotBeReusedForAnotherOperation() {
        var account = service.login("tenant-a", List.of(phone("13800000001")), "request-login-0001", "network");
        var principal = new ConsumerPrincipal(account.getId(), "tenant-a", "h5");
        var consents = context.getBean(ConsumerConsentService.class);
        var evidence = new ConsumerConsentService.Evidence("127.0.0.1", "test-client");
        consents.withdraw(principal, AgreementType.HAND_PHOTO, "request-withdraw-001", evidence);
        assertThrows(NailBusinessException.class, () -> consents.withdraw(principal, AgreementType.MARKETING, "request-withdraw-001", evidence));
        assertEquals(1, count("nail_consumer_consent"));
    }

}
