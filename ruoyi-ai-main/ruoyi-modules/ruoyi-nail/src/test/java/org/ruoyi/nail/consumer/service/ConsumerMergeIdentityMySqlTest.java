package org.ruoyi.nail.consumer.service;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.ruoyi.nail.consumer.dto.AddressDetails;
import org.ruoyi.nail.consumer.mapper.ConsumerIdentityMapper;
import org.ruoyi.nail.consumer.mapper.ConsumerMergeIdentityMapper;
import org.ruoyi.nail.consumer.merge.*;
import org.ruoyi.nail.consumer.security.ConsumerDataCipher;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.List;
import java.util.concurrent.*;
import java.util.function.Supplier;
import static org.junit.jupiter.api.Assertions.*;

@Tag("dev")
@EnabledIfSystemProperty(named="nail.test.mysql", matches="true")
class ConsumerMergeIdentityMySqlTest extends ConsumerMySqlTestSupport {
    private record Pair(ConsumerPrincipal target, ConsumerPrincipal source, Long id) { }
    private Pair request() {
        var target = new ConsumerPrincipal(service.login("tenant-a", List.of(phone("13800000001")), "identity-login-target", "network").getId(), "tenant-a", "h5");
        var source = new ConsumerPrincipal(service.login("tenant-a", List.of(phone("13800000002")), "identity-login-source", "network").getId(), "tenant-a", "h5");
        var proofs = context.getBean(ConsumerMergeProofService.class);
        var cipher = context.getBean(ConsumerDataCipher.class);
        var a = proofs.issue(target, "PHONE", List.of(phone("13800000001")), "identity-proof-target", cipher.fingerprint("test", "a"), "network");
        var b = proofs.issue(target, "PHONE", List.of(phone("13800000002")), "identity-proof-source", cipher.fingerprint("test", "b"), "network");
        var request = context.getBean(ConsumerMergeRequestService.class).open(target, a.proofToken(), b.proofToken(), "identity-open-request");
        return new Pair(target, source, Long.valueOf(request.id()));
    }
    private ConsumerMergeIdentityTransfer transfer() { return context.getBean(ConsumerMergeIdentityTransfer.class); }
    private ConsumerIdentityMapper identities() { return context.getBean(ConsumerIdentityMapper.class); }
    private ConsumerMergeIdentityMapper mapper() { return context.getBean(ConsumerMergeIdentityMapper.class); }
    private <T> T tx(Supplier<T> work) {
        var transaction = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        return transaction.execute(status -> work.get());
    }
    private void conflict(Runnable work) {
        assertEquals(NailErrorCode.CONSUMER_MERGE_TRANSFER_CONFLICT, assertThrows(NailBusinessException.class, work::run).getErrorCode());
    }

    @Test void preservesIdentityCipherAndBothMembershipHistoriesAcrossIdempotentTransferAndRollback() {
        var pair = request();
        service.login("tenant-b", List.of(phone("13800000002")), "identity-join-source", "network");
        jdbc.update("UPDATE nail_consumer_tenant SET create_time='2026-01-01 00:00:00.123' WHERE consumer_id=?", pair.source().consumerId());
        var sourceIdentity = identities().listForConsumer(pair.source().consumerId()).get(0);
        var oldTargetMemberships = tx(() -> mapper().memberships(pair.target().consumerId()));
        var oldSourceMemberships = tx(() -> mapper().memberships(pair.source().consumerId()));
        var receipt = tx(() -> transfer().transfer(pair.id()));
        assertEquals(new ConsumerMergeIdentityTransfer.Receipt(1, 2), receipt);
        assertEquals(receipt, tx(() -> transfer().transfer(pair.id())));
        assertTrue(identities().listForConsumer(pair.source().consumerId()).isEmpty());
        assertEquals(2, identities().listForConsumer(pair.target().consumerId()).size());
        assertEquals(sourceIdentity.getExternalCipher(), jdbc.queryForObject("SELECT external_cipher FROM nail_consumer_identity WHERE id=?", String.class, sourceIdentity.getId()));
        assertEquals(2, tx(() -> mapper().memberships(pair.target().consumerId())).size());
        assertTrue(tx(() -> mapper().memberships(pair.source().consumerId())).isEmpty());
        assertEquals(oldTargetMemberships.get(0).createTime(), tx(() -> mapper().memberships(pair.target().consumerId())).get(0).createTime());
        assertEquals(receipt, tx(() -> transfer().rollback(pair.id())));
        assertEquals(receipt, tx(() -> transfer().rollback(pair.id())));
        assertEquals(oldTargetMemberships, tx(() -> mapper().memberships(pair.target().consumerId())));
        assertEquals(oldSourceMemberships, tx(() -> mapper().memberships(pair.source().consumerId())));
        assertEquals(sourceIdentity.getId(), identities().listForConsumer(pair.source().consumerId()).get(0).getId());
        conflict(() -> tx(() -> transfer().transfer(pair.id())));
    }

    @Test void laterIdentityBindingPreventsRollbackAndPreservesNewIdentity() {
        var pair = request(); tx(() -> transfer().transfer(pair.id()));
        service.bind(pair.target(), List.of(phone("13800000003")), "identity-bind-after", "network");
        conflict(() -> tx(() -> transfer().rollback(pair.id())));
        assertEquals(3, identities().listForConsumer(pair.target().consumerId()).size());
        assertEquals("APPLIED", jdbc.queryForObject("SELECT status FROM nail_consumer_merge_identity_batch", String.class));
    }

    @Test void alteredIdentityCipherCannotBeOverwrittenByRollback() {
        var pair = request(); tx(() -> transfer().transfer(pair.id()));
        jdbc.update("UPDATE nail_consumer_identity SET external_cipher='changed' WHERE consumer_id=?", pair.target().consumerId());
        conflict(() -> tx(() -> transfer().rollback(pair.id())));
        assertEquals(2, identities().listForConsumer(pair.target().consumerId()).size());
    }

    @Test void joiningNewTenantOrChangingMembershipTimePreventsRollback() {
        var pair = request(); tx(() -> transfer().transfer(pair.id()));
        service.login("tenant-b", List.of(phone("13800000001")), "identity-join-later", "network");
        conflict(() -> tx(() -> transfer().rollback(pair.id())));
        jdbc.update("DELETE FROM nail_consumer_tenant WHERE consumer_id=? AND tenant_id='tenant-b'", pair.target().consumerId());
        jdbc.update("UPDATE nail_consumer_tenant SET create_time='2020-01-01' WHERE consumer_id=?", pair.target().consumerId());
        conflict(() -> tx(() -> transfer().rollback(pair.id())));
        assertEquals(0, tx(() -> mapper().memberships(pair.source().consumerId())).size());
    }

    @Test void outerFailureRollsBackIdentityAddressAndJournalsTogether() {
        var pair = request();
        var addresses = context.getBean(ConsumerAddressService.class);
        addresses.create(pair.source(), new AddressDetails("测试", "13800000002", "湖南省", "长沙市", "岳麓区", "测试地址", "410000"), true, "identity-address-create");
        assertThrows(IllegalStateException.class, () -> tx(() -> {
            transfer().transfer(pair.id());
            context.getBean(ConsumerMergeAddressTransfer.class).transfer(pair.id());
            throw new IllegalStateException("Coordinator audit failed");
        }));
        assertEquals(1, identities().listForConsumer(pair.source().consumerId()).size());
        assertEquals(1, addresses.list(pair.source().consumerId()).size());
        assertEquals(0, count("nail_consumer_merge_identity_batch"));
        assertEquals(0, count("nail_consumer_merge_address_batch"));
        assertEquals(0, count("nail_consumer_merge_membership_item"));
    }

    @Test void missingTransactionAndWrongOuterIsolationAreRejected() {
        var pair = request();
        assertThrows(IllegalTransactionStateException.class, () -> transfer().transfer(pair.id()));
        var transaction = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        assertThrows(IllegalStateException.class, () -> transaction.execute(status -> transfer().transfer(pair.id())));
        assertEquals(0, count("nail_consumer_merge_identity_batch"));
    }

    @Test void concurrentTransfersCommitOneJournal() throws Exception {
        var pair = request(); var executor = Executors.newFixedThreadPool(2);
        try {
            var calls = List.<Callable<ConsumerMergeIdentityTransfer.Receipt>>of(
                () -> tx(() -> transfer().transfer(pair.id())), () -> tx(() -> transfer().transfer(pair.id())));
            for (var result : executor.invokeAll(calls)) assertEquals(new ConsumerMergeIdentityTransfer.Receipt(1, 1), result.get(10, TimeUnit.SECONDS));
        } finally { executor.shutdownNow(); }
        assertEquals(1, count("nail_consumer_merge_identity_batch"));
        assertEquals(2, count("nail_consumer_merge_identity_item"));
        assertEquals(1, count("nail_consumer_tenant"));
    }

    @Test void aNewIdentityBoundBeforeExecutionIsIncludedByScopeCheck() {
        var pair = request();
        service.bind(pair.target(), List.of(phone("13800000003")), "identity-bind-before", "network");
        assertEquals(new ConsumerMergeIdentityTransfer.Receipt(1, 1), tx(() -> transfer().transfer(pair.id())));
        assertEquals(3, count("nail_consumer_merge_identity_item"));
        assertEquals(3, identities().listForConsumer(pair.target().consumerId()).size());
    }

    @Test void bindingCommittedDuringIdentityLockWaitForcesFreshTransferInsteadOfLosingIdentity() throws Exception {
        var pair = request(); var executor = Executors.newSingleThreadExecutor();
        try {
            var pending = tx(() -> {
                var firstHash = jdbc.queryForObject("SELECT MIN(external_hash) FROM nail_consumer_identity", String.class);
                identities().lockIdentity(firstHash);
                var future = executor.submit(() -> tx(() -> transfer().transfer(pair.id())));
                awaitIdentityWait();
                service.bind(pair.target(), List.of(phone("13800000003")), "identity-bind-racing", "network");
                return future;
            });
            var failure = assertThrows(ExecutionException.class, () -> pending.get(10, TimeUnit.SECONDS));
            assertEquals(NailErrorCode.CONSUMER_MERGE_TRANSFER_CONFLICT, ((NailBusinessException) failure.getCause()).getErrorCode());
            assertEquals(0, count("nail_consumer_merge_identity_batch"));
            assertEquals(new ConsumerMergeIdentityTransfer.Receipt(1, 1), tx(() -> transfer().transfer(pair.id())));
            assertEquals(3, count("nail_consumer_merge_identity_item"));
        } finally { executor.shutdownNow(); }
    }

    private void awaitIdentityWait() {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < until) {
            int waits = jdbc.queryForObject("""
                SELECT COUNT(*) FROM performance_schema.data_lock_waits w
                JOIN performance_schema.data_locks l ON l.ENGINE_LOCK_ID=w.REQUESTING_ENGINE_LOCK_ID
                WHERE l.OBJECT_SCHEMA=DATABASE() AND l.OBJECT_NAME='nail_consumer_identity'
                """, Integer.class);
            if (waits > 0) return;
            try { Thread.sleep(20); } catch (InterruptedException failure) { Thread.currentThread().interrupt(); throw new IllegalStateException(failure); }
        }
        fail("Expected a real identity row-lock wait before binding a new identity");
    }

    @Test void privacyBlocksUnfinishedIdentityTransferAndErasesOnlyClosedEvidenceAtomically() {
        var pair = request(); tx(() -> transfer().transfer(pair.id()));
        jdbc.update("UPDATE nail_consumer_merge_request SET expires_at=UTC_TIMESTAMP(3)-INTERVAL 1 SECOND WHERE id=?", pair.id());
        context.getBean(ConsumerMergeRequestService.class).expireRequest(pair.id());
        var privacy = context.getBean(ConsumerMergePrivacyContributor.class);
        for (var owner : List.of(pair.target().consumerId(), pair.source().consumerId())) {
            assertEquals(List.of("IDENTITY_MERGE_TRANSFER_REVIEW"), tx(() -> privacy.deletionBlockers(owner)));
            assertEquals(0, tx(() -> privacy.erase(owner)).get("identityTransferEvidence"));
        }
        tx(() -> transfer().rollback(pair.id()));
        assertTrue(tx(() -> privacy.deletionBlockers(pair.source().consumerId())).isEmpty());
        assertThrows(IllegalStateException.class, () -> tx(() -> { privacy.erase(pair.source().consumerId()); throw new IllegalStateException("Other domain failed"); }));
        assertEquals(2, count("nail_consumer_merge_identity_item"));
        var result = tx(() -> privacy.erase(pair.source().consumerId()));
        assertEquals(2, result.get("identityTransferEvidence")); assertEquals(2, result.get("membershipTransferEvidence"));
        assertEquals(1, count("nail_consumer_merge_identity_batch"));
        assertEquals(2, count("nail_consumer_identity"));
    }
}
