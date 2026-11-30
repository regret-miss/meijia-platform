package org.ruoyi.nail.consumer.service;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.ruoyi.nail.consumer.domain.VerifiedIdentity;
import org.ruoyi.nail.consumer.merge.ConsumerMergePrivacyContributor;
import org.ruoyi.nail.consumer.merge.ConsumerMergeProofService;
import org.ruoyi.nail.consumer.merge.ConsumerMergeRequestService;
import org.ruoyi.nail.consumer.security.ConsumerDataCipher;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import static org.junit.jupiter.api.Assertions.*;

@Tag("dev")
@EnabledIfSystemProperty(named="nail.test.mysql", matches="true")
class ConsumerMergeMySqlTest extends ConsumerMySqlTestSupport {
    private ConsumerMergeProofService proofs() { return context.getBean(ConsumerMergeProofService.class); }
    private ConsumerMergeRequestService requests() { return context.getBean(ConsumerMergeRequestService.class); }
    private ConsumerPrincipal account(String phone) {
        var account = service.login("tenant-a", List.of(phone(phone)), "merge-login-" + phone, "network");
        return new ConsumerPrincipal(account.getId(), "tenant-a", "h5");
    }
    private ConsumerMergeProofService.Ticket proof(ConsumerPrincipal requester, String phone, String request) {
        return proofs().issue(requester, "PHONE", List.of(phone(phone)), request, hash(request), "network");
    }
    private String hash(String value) { return context.getBean(ConsumerDataCipher.class).fingerprint("merge-test", value); }

    @Test void freshProofsAreEncryptedScopedReplayableAndPendingRequestNeverMovesOwnership() {
        var target = account("13800000001"); var source = account("13800000002");
        var a = proof(target, "13800000001", "merge-proof-target-001");
        var b = proof(target, "13800000002", "merge-proof-source-001");
        assertTrue(a.currentAccount()); assertFalse(b.currentAccount());
        assertEquals(a, proofs().replay(target, "PHONE", "merge-proof-target-001", hash("merge-proof-target-001")));
        assertFalse(a.toString().contains(a.proofToken()));
        var stored = jdbc.queryForObject("SELECT token_cipher FROM nail_consumer_merge_proof WHERE verified_consumer_id=?", String.class, source.consumerId());
        assertNotEquals(b.proofToken(), stored); assertTrue(stored.startsWith("v1:"));
        var request = requests().open(target, a.proofToken(), b.proofToken(), "merge-open-request-001");
        assertEquals("PENDING_REVIEW", request.status());
        assertTrue(Math.abs(java.time.Duration.between(request.createdAt(), java.time.Instant.now()).toSeconds()) < 10,
            "Creation timestamps must be UTC regardless of the database host timezone");
        assertEquals(request, requests().open(target, a.proofToken(), b.proofToken(), "merge-open-request-001"));
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM nail_consumer_merge_proof WHERE consumed_by=? AND token_cipher IS NULL", Integer.class, Long.valueOf(request.id())));
        assertEquals(source.consumerId(), service.login("tenant-a", List.of(phone("13800000002")), "merge-login-after-001", "network").getId());
        assertEquals("ACTIVE", service.requireActive(source.consumerId()).getStatus());
        assertEquals(2, count("nail_consumer_identity"));
    }

    @Test void ticketsCannotChooseAnotherTargetOrCrossRequesterSiteOrTenant() {
        var target = account("13800000001"); var source = account("13800000002"); var stranger = account("13800000003");
        var a = proof(target, "13800000001", "merge-proof-target-001"); var b = proof(target, "13800000002", "merge-proof-source-001");
        assertThrows(NailBusinessException.class, () -> requests().open(target, b.proofToken(), a.proofToken(), "merge-open-reversed-01"));
        assertThrows(NailBusinessException.class, () -> requests().open(stranger, a.proofToken(), b.proofToken(), "merge-open-stranger-01"));
        assertThrows(NailBusinessException.class, () -> requests().open(new ConsumerPrincipal(target.consumerId(), "tenant-a", "mini"), a.proofToken(), b.proofToken(), "merge-open-wrongsite-1"));
        assertThrows(NailBusinessException.class, () -> requests().open(new ConsumerPrincipal(target.consumerId(), "tenant-b", "h5"), a.proofToken(), b.proofToken(), "merge-open-wrongtenant"));
        assertThrows(NailBusinessException.class, () -> requests().open(target, a.proofToken(), a.proofToken(), "merge-open-sametoken-1"));
        var request = requests().open(target, a.proofToken(), b.proofToken(), "merge-open-request-001");
        assertFalse(requests().get(source, Long.valueOf(request.id())).keepsCurrentAccount());
        assertThrows(NailBusinessException.class, () -> requests().get(stranger, Long.valueOf(request.id())));
        assertThrows(NailBusinessException.class, () -> requests().review("tenant-b", Long.valueOf(request.id())));
    }

    @Test void identityChangedAfterVerificationAndExpiredProofsAreRejectedWithoutConsumingOtherProof() {
        var target = account("13800000001"); var source = account("13800000002");
        var a = proof(target, "13800000001", "merge-proof-target-001"); var b = proof(target, "13800000002", "merge-proof-source-001");
        jdbc.update("UPDATE nail_consumer_identity SET consumer_id=? WHERE consumer_id=?", target.consumerId(), source.consumerId());
        assertThrows(NailBusinessException.class, () -> requests().open(target, a.proofToken(), b.proofToken(), "merge-open-changed-001"));
        assertEquals(0, count("nail_consumer_merge_request"));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM nail_consumer_merge_proof WHERE consumed_by IS NOT NULL", Integer.class));
        jdbc.update("UPDATE nail_consumer_merge_proof SET expires_at=UTC_TIMESTAMP(3)-INTERVAL 1 SECOND WHERE verified_consumer_id=?", source.consumerId());
        assertThrows(NailBusinessException.class, () -> requests().open(target, a.proofToken(), b.proofToken(), "merge-open-expired-001"));
    }

    @Test void concurrentIdenticalSubmissionsCreateOneRequestAndOneReceipt() throws Exception {
        var target = account("13800000001"); account("13800000002");
        var a = proof(target, "13800000001", "merge-proof-target-001"); var b = proof(target, "13800000002", "merge-proof-source-001");
        var executor = Executors.newFixedThreadPool(6);
        try {
            var calls = IntStream.range(0, 12).<Callable<String>>mapToObj(i -> () -> requests().open(target, a.proofToken(), b.proofToken(), "merge-open-concurrent").id()).toList();
            var ids = new HashSet<String>();
            for (var result : executor.invokeAll(calls)) ids.add(result.get(15, TimeUnit.SECONDS));
            assertEquals(1, ids.size());
        } finally { executor.shutdownNow(); }
        assertEquals(1, count("nail_consumer_merge_request"));
        assertEquals(3, count("nail_consumer_merge_action"));
    }

    @Test void aSecondLiveCaseIsBlockedAndCancelledProofsCannotBeReused() {
        var target = account("13800000001"); account("13800000002");
        var a = proof(target, "13800000001", "merge-proof-target-001"); var b = proof(target, "13800000002", "merge-proof-source-001");
        var a2 = proof(target, "13800000001", "merge-proof-target-002"); var b2 = proof(target, "13800000002", "merge-proof-source-002");
        var first = requests().open(target, a.proofToken(), b.proofToken(), "merge-open-request-001");
        var failure = assertThrows(NailBusinessException.class, () -> requests().open(target, a2.proofToken(), b2.proofToken(), "merge-open-request-002"));
        assertEquals(NailErrorCode.CONSUMER_MERGE_PENDING, failure.getErrorCode());
        var cancelled = requests().cancel(target, Long.valueOf(first.id()), first.version(), "merge-cancel-request-1");
        assertEquals("CANCELLED", cancelled.status());
        assertEquals(cancelled, requests().cancel(target, Long.valueOf(first.id()), first.version(), "merge-cancel-request-1"));
        assertThrows(NailBusinessException.class, () -> requests().open(target, a.proofToken(), b.proofToken(), "merge-open-reused-0001"));
        assertEquals("PENDING_REVIEW", requests().open(target, a2.proofToken(), b2.proofToken(), "merge-open-request-002").status());
    }

    @Test void differentConcurrentProofPairsCannotOpenOverlappingCases() throws Exception {
        var target = account("13800000001"); account("13800000002");
        var a = proof(target, "13800000001", "merge-proof-target-001"); var b = proof(target, "13800000002", "merge-proof-source-001");
        var a2 = proof(target, "13800000001", "merge-proof-target-002"); var b2 = proof(target, "13800000002", "merge-proof-source-002");
        var executor = Executors.newFixedThreadPool(2);
        var ready = new java.util.concurrent.CyclicBarrier(2);
        try {
            var results = executor.invokeAll(List.<Callable<String>>of(
                () -> { ready.await(); return openOrConflict(target, a, b, "merge-open-overlap-001"); },
                () -> { ready.await(); return openOrConflict(target, a2, b2, "merge-open-overlap-002"); }));
            var outcomes = new HashSet<String>();
            for (var result : results) outcomes.add(result.get(15, TimeUnit.SECONDS));
            assertEquals(java.util.Set.of("PENDING_REVIEW", NailErrorCode.CONSUMER_MERGE_PENDING.getCode()), outcomes);
            assertEquals(1, count("nail_consumer_merge_request"));
        } finally { executor.shutdownNow(); }
    }

    private String openOrConflict(ConsumerPrincipal principal, ConsumerMergeProofService.Ticket target,
        ConsumerMergeProofService.Ticket source, String request) {
        try { return requests().open(principal, target.proofToken(), source.proofToken(), request).status(); }
        catch (NailBusinessException failure) { return failure.getErrorCode().getCode(); }
    }

    @Test void rejectionRequiresMatchingTenantVersionAndCommandPayload() {
        var target = account("13800000001"); account("13800000002");
        var a = proof(target, "13800000001", "merge-proof-target-001"); var b = proof(target, "13800000002", "merge-proof-source-001");
        Long id = Long.valueOf(requests().open(target, a.proofToken(), b.proofToken(), "merge-open-request-001").id());
        assertThrows(NailBusinessException.class, () -> requests().reject("tenant-b", 100L, id, 0, ConsumerMergeRequestService.Rejection.IDENTITY_UNCLEAR, "merge-reject-request-1"));
        assertThrows(NailBusinessException.class, () -> requests().reject("tenant-a", 100L, id, 1, ConsumerMergeRequestService.Rejection.IDENTITY_UNCLEAR, "merge-reject-request-1"));
        var result = requests().reject("tenant-a", 100L, id, 0, ConsumerMergeRequestService.Rejection.IDENTITY_UNCLEAR, "merge-reject-request-1");
        assertEquals("REJECTED", result.status());
        assertEquals(result, requests().reject("tenant-a", 100L, id, 0, ConsumerMergeRequestService.Rejection.IDENTITY_UNCLEAR, "merge-reject-request-1"));
        assertThrows(NailBusinessException.class, () -> requests().reject("tenant-a", 100L, id, 0, ConsumerMergeRequestService.Rejection.USER_WITHDREW, "merge-reject-request-1"));
    }

    @Test void privacyBlocksPendingCaseAndErasesProofMaterialAfterCancellation() {
        var target = account("13800000001"); account("13800000002");
        var a = proof(target, "13800000001", "merge-proof-target-001"); var b = proof(target, "13800000002", "merge-proof-source-001");
        Long id = Long.valueOf(requests().open(target, a.proofToken(), b.proofToken(), "merge-open-request-001").id());
        var privacy = context.getBean(ConsumerMergePrivacyContributor.class);
        var transaction = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
        transaction.executeWithoutResult(status -> assertEquals(List.of("IDENTITY_MERGE_PENDING"), privacy.deletionBlockers(target.consumerId())));
        String exported = privacy.exportData(target.consumerId()).toString();
        assertFalse(exported.contains(a.proofToken())); assertFalse(exported.contains("13800000001"));
        requests().cancel(target, id, 0, "merge-cancel-request-1");
        transaction.executeWithoutResult(status -> { assertTrue(privacy.deletionBlockers(target.consumerId()).isEmpty()); privacy.erase(target.consumerId()); });
        assertEquals(0, count("nail_consumer_merge_proof_identity"));
        assertEquals(1, count("nail_consumer_merge_request"));
    }

    @Test void expiryIsAuditedOnceAndPrematureScanDoesNotPreventLaterExpiry() {
        var target = account("13800000001"); account("13800000002");
        var a = proof(target, "13800000001", "merge-proof-target-001"); var b = proof(target, "13800000002", "merge-proof-source-001");
        Long id = Long.valueOf(requests().open(target, a.proofToken(), b.proofToken(), "merge-open-request-001").id());
        requests().expireRequest(id);
        assertEquals("PENDING_REVIEW", requests().get(target, id).status());
        jdbc.update("UPDATE nail_consumer_merge_request SET expires_at=UTC_TIMESTAMP(3)-INTERVAL 1 SECOND WHERE id=?", id);
        requests().expireRequest(id); requests().expireRequest(id);
        assertEquals("EXPIRED", requests().get(target, id).status());
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM nail_consumer_merge_action WHERE operation='EXPIRE'", Integer.class));
    }

    @Test void unboundOrConflictingProviderProofsNeverCreateOwnersAndFailedAuditRollsBackTicket() {
        var target = account("13800000001"); var source = account("13800000002");
        var openId = new VerifiedIdentity(VerifiedIdentity.Type.WECHAT_OPENID, "app", "verified-openid");
        var unionId = new VerifiedIdentity(VerifiedIdentity.Type.WECHAT_UNIONID, "platform", "verified-unionid");
        service.bind(target, List.of(openId), "merge-bind-openid-001", "network");
        service.bind(source, List.of(unionId), "merge-bind-unionid-01", "network");
        assertThrows(NailBusinessException.class, () -> proof(target, "13800000003", "merge-proof-unbound-01"));
        assertThrows(NailBusinessException.class, () -> proofs().issue(target, "WECHAT", List.of(openId, unionId), "merge-proof-conflict-1", hash("conflict"), "network"));
        assertThrows(RuntimeException.class, () -> proofs().issue(target, "PHONE", List.of(phone("13800000001")), "merge-proof-auditfail1", hash("audit-fail"), null));
        assertEquals(2, count("nail_consumer")); assertEquals(4, count("nail_consumer_identity"));
        assertEquals(0, count("nail_consumer_merge_proof")); assertEquals(0, count("nail_consumer_merge_action"));
    }
}
