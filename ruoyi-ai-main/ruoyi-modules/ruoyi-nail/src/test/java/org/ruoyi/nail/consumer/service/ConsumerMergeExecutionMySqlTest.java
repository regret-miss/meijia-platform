package org.ruoyi.nail.consumer.service;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.ruoyi.nail.consumer.domain.AgreementType;
import org.ruoyi.nail.consumer.dto.AddressDetails;
import org.ruoyi.nail.consumer.mapper.ConsumerIdentityMapper;
import org.ruoyi.nail.consumer.merge.*;
import org.ruoyi.nail.consumer.privacy.ConsumerPrivacyService;
import org.ruoyi.nail.consumer.security.ConsumerDataCipher;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.List;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

@Tag("dev")
@EnabledIfSystemProperty(named="nail.test.mysql", matches="true")
class ConsumerMergeExecutionMySqlTest extends ConsumerMySqlTestSupport {
    private record Pair(ConsumerPrincipal target, ConsumerPrincipal source, Long id, Long address) { }
    private Pair request() {
        var target = new ConsumerPrincipal(service.login("tenant-a", List.of(phone("13800000001")), "execute-login-target", "network").getId(), "tenant-a", "h5");
        var source = new ConsumerPrincipal(service.login("tenant-a", List.of(phone("13800000002")), "execute-login-source", "network").getId(), "tenant-a", "h5");
        var proofs = context.getBean(ConsumerMergeProofService.class); var cipher = context.getBean(ConsumerDataCipher.class);
        var a = proofs.issue(target, "PHONE", List.of(phone("13800000001")), "execute-proof-target", cipher.fingerprint("test", "a"), "network");
        var b = proofs.issue(target, "PHONE", List.of(phone("13800000002")), "execute-proof-source", cipher.fingerprint("test", "b"), "network");
        var id = context.getBean(ConsumerMergeRequestService.class).open(target, a.proofToken(), b.proofToken(), "execute-open-request").id();
        var address = context.getBean(ConsumerAddressService.class).create(source,
            new AddressDetails("测试", "13800000002", "湖南省", "长沙市", "岳麓区", "执行测试地址", "410000"), true, "execute-address-create");
        return new Pair(target, source, Long.valueOf(id), Long.valueOf(address.resourceId()));
    }
    private ConsumerMergeExecutionService execution() { return context.getBean(ConsumerMergeExecutionService.class); }
    private String digest(Pair pair) { return context.getBean(ConsumerMergeAssessmentService.class).assess("tenant-a", pair.id()).digest(); }
    private String state(Pair pair) { return context.getBean(ConsumerMergeRequestService.class).review("tenant-a", pair.id()).status(); }
    private org.ruoyi.nail.consumer.domain.ConsumerAccount account(ConsumerPrincipal principal) { return context.getBean(ConsumerIdentityMapper.class).findConsumer(principal.consumerId()); }
    private void execute(Pair pair) { execution().execute("tenant-a", 100L, pair.id(), 0, digest(pair), "execute-approved-001"); }
    private void rollback(Pair pair) { execution().rollback("tenant-a", 100L, pair.id(), 1, ConsumerMergeExecutionService.RollbackReason.INCORRECT_MATCH, "execute-rollback-001"); }

    @Test void mergeAndRollbackCommitAllOwnershipAndMonotonicallyInvalidateBothPrincipals() {
        var pair = request(); String digest = digest(pair);
        var result = execution().execute("tenant-a", 100L, pair.id(), 0, digest, "execute-approved-001");
        assertEquals(result, execution().execute("tenant-a", 100L, pair.id(), 0, digest, "execute-approved-001"));
        assertEquals("EXECUTED", state(pair)); assertEquals("MERGED", account(pair.source()).getStatus());
        assertEquals(1, account(pair.target()).getSessionEpoch()); assertEquals(1, account(pair.source()).getSessionEpoch());
        assertThrows(NailBusinessException.class, () -> pair.target().requireAccount(account(pair.target())));
        assertThrows(NailBusinessException.class, () -> pair.source().requireAccount(account(pair.source())));
        assertEquals(1, context.getBean(ConsumerAddressService.class).list(pair.target().consumerId()).size());
        assertEquals(0, context.getBean(ConsumerAddressService.class).list(pair.source().consumerId()).size());
        rollback(pair); rollback(pair);
        assertEquals("ROLLED_BACK", state(pair)); assertEquals("ACTIVE", account(pair.source()).getStatus());
        assertEquals(2, account(pair.target()).getSessionEpoch()); assertEquals(2, account(pair.source()).getSessionEpoch());
        assertThrows(NailBusinessException.class, () -> pair.source().requireAccount(account(pair.source())));
        assertEquals(1, context.getBean(ConsumerAddressService.class).list(pair.source().consumerId()).size());
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM nail_consumer_merge_action WHERE operation='EXECUTE'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM nail_consumer_merge_action WHERE operation='ROLLBACK'", Integer.class));
    }

    @Test void staleAssessmentAndWrongTenantOrVersionNeverMoveResources() {
        var pair = request(); var old = digest(pair);
        service.login("tenant-a", List.of(phone("13800000001")), "execute-later-login", "network");
        assertThrows(NailBusinessException.class, () -> execution().execute("tenant-a", 100L, pair.id(), 0, old, "execute-stale-001"));
        assertThrows(NailBusinessException.class, () -> execution().execute("tenant-b", 100L, pair.id(), 0, digest(pair), "execute-wrong-tenant"));
        assertThrows(NailBusinessException.class, () -> execution().execute("tenant-a", 100L, pair.id(), 1, digest(pair), "execute-wrong-version"));
        assertEquals(0, count("nail_consumer_merge_execution")); assertEquals("PENDING_REVIEW", state(pair));
        execute(pair);
        assertEquals("EXECUTED", state(pair));
    }

    @Test void laterLoginBlocksRollbackEvenWithoutChangingAddressOrMembership() {
        var pair = request(); execute(pair);
        var loggedIn = service.login("tenant-a", List.of(phone("13800000002")), "execute-login-merged", "network");
        assertEquals(pair.target().consumerId(), loggedIn.getId());
        assertThrows(NailBusinessException.class, () -> rollback(pair));
        assertEquals("EXECUTED", state(pair)); assertEquals("MERGED", account(pair.source()).getStatus());
        assertEquals(1, account(pair.target()).getSessionEpoch());
    }

    @Test void auditTransactionFailureRollsBackEpochsAndAllParticipants() {
        var pair = request(); var digest = digest(pair);
        var transaction = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        assertThrows(IllegalStateException.class, () -> transaction.execute(status -> {
            execution().execute("tenant-a", 100L, pair.id(), 0, digest, "execute-outer-failure");
            throw new IllegalStateException("Audit persistence failed");
        }));
        assertEquals(0, count("nail_consumer_merge_execution")); assertEquals(0, count("nail_consumer_merge_identity_batch"));
        assertEquals(0, count("nail_consumer_merge_address_batch"));
        assertEquals(0, account(pair.target()).getSessionEpoch()); assertEquals("ACTIVE", account(pair.source()).getStatus());
        assertEquals("PENDING_REVIEW", state(pair));
        execute(pair);
    }

    @Test void privacyAndExpiredVerificationCannotBeApproved() {
        var pair = request();
        context.getBean(ConsumerPrivacyService.class).submit(pair.source(), ConsumerPrivacyService.RequestType.DELETE, "本人申请", "execute-privacy-request");
        assertThrows(NailBusinessException.class, () -> execute(pair));
        jdbc.update("UPDATE nail_consumer_data_request SET status='REJECTED'");
        jdbc.update("UPDATE nail_consumer_merge_request SET expires_at=UTC_TIMESTAMP(3)-INTERVAL 1 SECOND WHERE id=?", pair.id());
        assertThrows(NailBusinessException.class, () -> execute(pair));
        assertEquals(0, count("nail_consumer_merge_execution"));
    }

    @Test void consentHistoryKeepsOriginalOwnerAndIsNotGrantedToTarget() {
        var pair = request();
        context.getBean(ConsumerConsentService.class).withdraw(pair.source(), AgreementType.HAND_PHOTO, "execute-consent-source",
            new ConsumerConsentService.Evidence("127.0.0.1", "test"));
        execute(pair);
        assertEquals(pair.source().consumerId(), jdbc.queryForObject("SELECT consumer_id FROM nail_consumer_consent", Long.class));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM nail_consumer_consent WHERE consumer_id=?", Integer.class, pair.target().consumerId()));
        rollback(pair);
    }

    @Test void competingApprovalsHaveExactlyOneExecutionAndOneAudit() throws Exception {
        var pair = request(); var digest = digest(pair); var executor = Executors.newFixedThreadPool(2);
        try {
            var jobs = List.<Callable<String>>of(() -> attempt(pair, digest, "execute-concurrent-a"), () -> attempt(pair, digest, "execute-concurrent-b"));
            var outcomes = new java.util.HashSet<String>();
            for (var future : executor.invokeAll(jobs)) outcomes.add(future.get(10, TimeUnit.SECONDS));
            assertEquals(java.util.Set.of("APPLIED", "CONFLICT"), outcomes);
        } finally { executor.shutdownNow(); }
        assertEquals(1, count("nail_consumer_merge_execution"));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM nail_consumer_merge_action WHERE operation='EXECUTE'", Integer.class));
        assertEquals(1, account(pair.target()).getSessionEpoch());
    }

    @Test void addressRollbackConflictUndoesEarlierIdentityRollbackInSameTransaction() {
        var pair = request(); execute(pair);
        jdbc.update("UPDATE nail_consumer_address SET payload_cipher='changed-after-merge' WHERE id=?", pair.address());
        assertThrows(NailBusinessException.class, () -> rollback(pair));
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM nail_consumer_identity WHERE consumer_id=?", Integer.class, pair.target().consumerId()));
        assertEquals("APPLIED", jdbc.queryForObject("SELECT status FROM nail_consumer_merge_identity_batch", String.class));
        assertEquals("APPLIED", jdbc.queryForObject("SELECT status FROM nail_consumer_merge_execution", String.class));
        assertEquals("MERGED", account(pair.source()).getStatus());
        assertEquals(1, account(pair.source()).getSessionEpoch());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM nail_consumer_merge_action WHERE operation='ROLLBACK'", Integer.class));
    }

    @Test void rollbackAuditFailureRestoresMergedStateAndCanBeRetried() {
        var pair = request(); execute(pair);
        var transaction = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        assertThrows(IllegalStateException.class, () -> transaction.execute(status -> {
            rollback(pair);
            throw new IllegalStateException("Rollback audit failed");
        }));
        assertEquals("EXECUTED", state(pair)); assertEquals("MERGED", account(pair.source()).getStatus());
        assertEquals(1, account(pair.target()).getSessionEpoch()); assertEquals(1, account(pair.source()).getSessionEpoch());
        assertEquals(0, context.getBean(ConsumerAddressService.class).list(pair.source().consumerId()).size());
        rollback(pair);
        assertEquals("ROLLED_BACK", state(pair)); assertEquals(2, account(pair.source()).getSessionEpoch());
    }

    @Test void experienceOwnershipRequiresManualReviewBeforeMergeAndRollback() {
        var pair = request(); String before = digest(pair);
        jdbc.update("INSERT INTO nail_experience_3d_design_grant VALUES ('tenant-a',501,?,UTC_TIMESTAMP(3))", pair.source().consumerId());
        var assessed = context.getBean(ConsumerMergeAssessmentService.class).assess("tenant-a",pair.id());
        assertFalse(assessed.eligible()); assertEquals(List.of("EXPERIENCE_OWNERSHIP_REVIEW"),assessed.domainBlockers());
        assertThrows(NailBusinessException.class, () -> execution().execute("tenant-a",100L,pair.id(),0,before,"execute-domain-blocked"));
        assertEquals(0,count("nail_consumer_merge_execution"));
        jdbc.update("DELETE FROM nail_experience_3d_design_grant WHERE consumer_id=?",pair.source().consumerId());
        execute(pair);
        jdbc.update("INSERT INTO nail_experience_3d_design_grant VALUES ('tenant-a',501,?,UTC_TIMESTAMP(3))", pair.target().consumerId());
        assertThrows(NailBusinessException.class, () -> rollback(pair));
        assertEquals("EXECUTED",state(pair));
    }

    private String attempt(Pair pair, String digest, String requestId) {
        try { return execution().execute("tenant-a", 100L, pair.id(), 0, digest, requestId).status(); }
        catch (NailBusinessException expected) { return "CONFLICT"; }
    }
}
