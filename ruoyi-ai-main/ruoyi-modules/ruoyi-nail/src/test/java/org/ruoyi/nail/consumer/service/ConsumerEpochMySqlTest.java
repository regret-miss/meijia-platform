package org.ruoyi.nail.consumer.service;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.ruoyi.nail.consumer.domain.AgreementType;
import org.ruoyi.nail.consumer.dto.AddressDetails;
import org.ruoyi.nail.consumer.mapper.ConsumerIdentityMapper;
import org.ruoyi.nail.consumer.merge.ConsumerMergeProofService;
import org.ruoyi.nail.consumer.merge.ConsumerMergeRequestService;
import org.ruoyi.nail.consumer.privacy.ConsumerPrivacyService;
import org.ruoyi.nail.consumer.security.ConsumerDataCipher;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.List;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

@Tag("dev")
@EnabledIfSystemProperty(named = "nail.test.mysql", matches = "true")
class ConsumerEpochMySqlTest extends ConsumerMySqlTestSupport {
    private ConsumerPrincipal owner(String phone) {
        var account = service.login("tenant-a", List.of(phone(phone)), "epoch-login-" + phone, "network");
        return new ConsumerPrincipal(account.getId(), "tenant-a", "h5", account.getSessionEpoch());
    }
    private ConsumerAddressService addresses() { return context.getBean(ConsumerAddressService.class); }
    private static AddressDetails details() { return new AddressDetails("李测试", "13800000001", "湖南省", "长沙市", "岳麓区", "测试地址", "410000"); }
    private int version(ConsumerPrincipal owner) { return service.requireActive(owner.consumerId()).getVersion(); }
    private void restoreAtNextEpoch(ConsumerPrincipal owner) {
        // Emulates a committed revoke/restore. The merge executor itself is tested separately when implemented.
        jdbc.update("UPDATE nail_consumer SET session_epoch=session_epoch+2,version=version+2 WHERE id=?", owner.consumerId());
    }
    private ConsumerMergeProofService.Ticket proof(ConsumerPrincipal requester, String phone, String request) {
        return context.getBean(ConsumerMergeProofService.class).issue(requester, "PHONE", List.of(phone(phone)), request,
            context.getBean(ConsumerDataCipher.class).fingerprint("epoch-test", request), "network");
    }

    @Test void restoredAccountRejectsStaleWritesEvenForAnExistingIdempotencyReceipt() {
        var owner = owner("13800000001");
        var created = addresses().create(owner, details(), true, "epoch-address-create1");
        restoreAtNextEpoch(owner);
        var current = new ConsumerPrincipal(owner.consumerId(), "tenant-a", "h5", 2);
        for (String request : List.of("epoch-address-create1", "epoch-address-create2")) {
            assertEquals(NailErrorCode.CONSUMER_VERIFICATION_FAILED,
                assertThrows(NailBusinessException.class, () -> addresses().create(owner, details(), true, request)).getErrorCode());
        }
        assertThrows(NailBusinessException.class, () -> service.bind(owner, List.of(phone("13800000002")), "epoch-stale-binding1", "network"));
        assertThrows(NailBusinessException.class, () -> context.getBean(ConsumerConsentService.class)
            .withdraw(owner, AgreementType.HAND_PHOTO, "epoch-stale-consent1", new ConsumerConsentService.Evidence("127.0.0.1", "test")));
        assertThrows(NailBusinessException.class, () -> context.getBean(ConsumerPrivacyService.class)
            .submit(owner, ConsumerPrivacyService.RequestType.DELETE, "删除", "epoch-stale-privacy1"));
        assertEquals(1, count("nail_consumer_identity"));
        assertEquals(1, count("nail_consumer_mutation"));
        assertEquals(0, count("nail_consumer_consent"));
        assertEquals(0, count("nail_consumer_data_request"));
        assertEquals(created, addresses().create(current, details(), true, "epoch-address-create1"));
        service.bind(current, List.of(phone("13800000002")), "epoch-fresh-binding1", "network");
        assertEquals(2, count("nail_consumer_identity"));
    }

    @Test void waitingAddressWriteRechecksEpochAfterObtainingTheDatabaseLock() throws Exception {
        var owner = owner("13800000001");
        var executor = Executors.newSingleThreadExecutor();
        var transaction = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
        try {
            Future<ConsumerMutationService.Receipt> blocked = transaction.execute(status -> {
                context.getBean(ConsumerIdentityMapper.class).lockConsumer(owner.consumerId());
                var write = executor.submit(() -> addresses().create(owner, details(), true, "epoch-waiting-write1"));
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                boolean waiting = false;
                while (System.nanoTime() < deadline) {
                    waiting = jdbc.queryForObject("""
                        SELECT COUNT(*) FROM performance_schema.data_lock_waits w
                        JOIN performance_schema.data_locks l ON l.ENGINE_LOCK_ID=w.REQUESTING_ENGINE_LOCK_ID
                        WHERE l.OBJECT_SCHEMA=DATABASE() AND l.OBJECT_NAME='nail_consumer'
                        """, Integer.class) > 0;
                    if (waiting) break;
                    try { Thread.sleep(20); } catch (InterruptedException failure) { Thread.currentThread().interrupt(); throw new IllegalStateException(failure); }
                }
                assertTrue(waiting, "Must observe an actual InnoDB row-lock wait before revoking the principal");
                restoreAtNextEpoch(owner);
                return write;
            });
            var failure = assertThrows(ExecutionException.class, () -> blocked.get(10, TimeUnit.SECONDS));
            assertEquals(NailErrorCode.CONSUMER_VERIFICATION_FAILED, ((NailBusinessException) failure.getCause()).getErrorCode());
            assertEquals(0, count("nail_consumer_address"));
            assertEquals(0, count("nail_consumer_mutation"));
        } finally { executor.shutdownNow(); }
    }

    @Test void accountActivityVersionChangesOnlyForCommittedNewMutations() {
        var owner = owner("13800000001"); int initial = version(owner);
        var created = addresses().create(owner, details(), true, "epoch-version-create1");
        assertEquals(initial + 1, version(owner));
        assertEquals(created, addresses().create(owner, details(), true, "epoch-version-create1"));
        assertEquals(initial + 1, version(owner));
        assertThrows(NailBusinessException.class, () -> addresses().update(owner, Long.valueOf(created.resourceId()), details(), false, 99, "epoch-version-failed1"));
        assertEquals(initial + 1, version(owner));
        var consents = context.getBean(ConsumerConsentService.class);
        var evidence = new ConsumerConsentService.Evidence("127.0.0.1", "test");
        consents.withdraw(owner, AgreementType.HAND_PHOTO, "epoch-version-consent", evidence);
        consents.withdraw(owner, AgreementType.HAND_PHOTO, "epoch-version-consent", evidence);
        assertEquals(initial + 2, version(owner));
        assertEquals(0, service.requireActive(owner.consumerId()).getSessionEpoch());
    }

    @Test void restoringTheProvenSourceInvalidatesTheProofWithoutChangingIdentityOwnership() {
        var target = owner("13800000001"); var source = owner("13800000002");
        var a = proof(target, "13800000001", "epoch-proof-target1");
        var b = proof(target, "13800000002", "epoch-proof-source1");
        restoreAtNextEpoch(source);
        assertThrows(NailBusinessException.class, () -> context.getBean(ConsumerMergeRequestService.class)
            .open(target, a.proofToken(), b.proofToken(), "epoch-open-source1"));
        assertEquals(0, count("nail_consumer_merge_request"));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM nail_consumer_merge_proof WHERE consumed_by IS NOT NULL", Integer.class));
    }

    @Test void freshTargetSessionCannotReuseTicketsIssuedForItsPreviousGeneration() {
        var target = owner("13800000001"); owner("13800000002");
        var a = proof(target, "13800000001", "epoch-proof-target1");
        var b = proof(target, "13800000002", "epoch-proof-source1");
        restoreAtNextEpoch(target);
        var current = new ConsumerPrincipal(target.consumerId(), "tenant-a", "h5", 2);
        assertThrows(NailBusinessException.class, () -> context.getBean(ConsumerMergeRequestService.class)
            .open(current, a.proofToken(), b.proofToken(), "epoch-open-target1"));
        assertThrows(NailBusinessException.class, () -> proof(current, "13800000001", "epoch-proof-target1"));
        assertThrows(NailBusinessException.class, () -> proof(target, "13800000001", "epoch-stale-issue1"));
        var freshA = proof(current, "13800000001", "epoch-fresh-target1");
        var freshB = proof(current, "13800000002", "epoch-fresh-source1");
        var request = context.getBean(ConsumerMergeRequestService.class).open(current, freshA.proofToken(), freshB.proofToken(), "epoch-open-fresh1");
        assertEquals(2, jdbc.queryForObject("SELECT target_epoch FROM nail_consumer_merge_request WHERE id=?", Long.class, Long.valueOf(request.id())));
    }
}
