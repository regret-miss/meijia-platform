package org.ruoyi.nail.consumer.service;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.ruoyi.nail.consumer.dto.AddressDetails;
import org.ruoyi.nail.consumer.merge.*;
import org.ruoyi.nail.consumer.security.ConsumerDataCipher;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.List;
import java.util.concurrent.*;
import java.util.function.Supplier;
import static org.junit.jupiter.api.Assertions.*;

@Tag("dev")
@EnabledIfSystemProperty(named="nail.test.mysql", matches="true")
class ConsumerMergeAddressMySqlTest extends ConsumerMySqlTestSupport {
    private record Pair(ConsumerPrincipal target, ConsumerPrincipal source, Long id) { }
    private Pair request() {
        var target = new ConsumerPrincipal(service.login("tenant-a", List.of(phone("13800000001")), "transfer-login-001", "network").getId(), "tenant-a", "h5");
        var source = new ConsumerPrincipal(service.login("tenant-a", List.of(phone("13800000002")), "transfer-login-002", "network").getId(), "tenant-a", "h5");
        var proofs = context.getBean(ConsumerMergeProofService.class); var cipher = cipher();
        var a = proofs.issue(target, "PHONE", List.of(phone("13800000001")), "transfer-proof-001", cipher.fingerprint("test", "a"), "network");
        var b = proofs.issue(target, "PHONE", List.of(phone("13800000002")), "transfer-proof-002", cipher.fingerprint("test", "b"), "network");
        var request = context.getBean(ConsumerMergeRequestService.class).open(target, a.proofToken(), b.proofToken(), "transfer-open-001");
        return new Pair(target, source, Long.valueOf(request.id()));
    }
    private ConsumerMergeAddressTransfer transfer() { return context.getBean(ConsumerMergeAddressTransfer.class); }
    private ConsumerDataCipher cipher() { return context.getBean(ConsumerDataCipher.class); }
    private ConsumerAddressService addresses() { return context.getBean(ConsumerAddressService.class); }
    private <T> T tx(Supplier<T> action) { return new TransactionTemplate(context.getBean(PlatformTransactionManager.class)).execute(status -> action.get()); }
    private AddressDetails details(String street) { return new AddressDetails("李测试", "13800000001", "湖南省", "长沙市", "岳麓区", street, "410000"); }
    private Long address(ConsumerPrincipal owner, String key) { return Long.valueOf(addresses().create(owner, details(key), false, key).resourceId()); }
    private String ciphertext(Long id) { return jdbc.queryForObject("SELECT payload_cipher FROM nail_consumer_address WHERE id=?", String.class, id); }

    @Test void transferReencryptsForTargetRetainsDefaultAndRollbackRestoresOwnershipWithNewVersions() {
        var pair = request(); var kept = address(pair.target(), "transfer-target-address");
        var moved = address(pair.source(), "transfer-source-address"); var secondary = address(pair.source(), "transfer-source-second");
        String original = ciphertext(moved);
        assertEquals(2, tx(() -> transfer().transfer(pair.id())));
        assertEquals(2, tx(() -> transfer().transfer(pair.id())));
        assertEquals(3, addresses().list(pair.target().consumerId()).size()); assertTrue(addresses().list(pair.source().consumerId()).isEmpty());
        assertEquals(kept.toString(), addresses().list(pair.target().consumerId()).get(0).id());
        assertNotEquals(original, ciphertext(moved));
        assertThrows(IllegalStateException.class, () -> cipher().decrypt("address:" + pair.source().consumerId() + ":" + moved, ciphertext(moved)));
        assertEquals("transfer-source-address", addresses().detail(pair.target(), moved, "transfer-read-target").details().street());
        assertThrows(NailBusinessException.class, () -> addresses().detail(pair.source(), moved, "transfer-read-source"));
        assertEquals(2, tx(() -> transfer().rollback(pair.id())));
        assertEquals(2, tx(() -> transfer().rollback(pair.id())));
        assertEquals(1, addresses().list(pair.target().consumerId()).size()); assertEquals(2, addresses().list(pair.source().consumerId()).size());
        var restored = addresses().detail(pair.source(), moved, "transfer-read-restored");
        assertTrue(restored.isDefault()); assertEquals(2, restored.version());
        assertEquals("transfer-source-second", addresses().detail(pair.source(), secondary, "transfer-read-second").details().street());
        assertNotEquals(original, ciphertext(moved));
        assertEquals(3, count("nail_consumer_merge_address_item"));
    }

    @Test void emptyTargetReceivesSourceDefault() {
        var pair = request(); Long moved = address(pair.source(), "transfer-empty-target");
        assertEquals(1, tx(() -> transfer().transfer(pair.id())));
        assertTrue(addresses().detail(pair.target(), moved, "transfer-empty-read1").isDefault());
        tx(() -> transfer().rollback(pair.id()));
        assertTrue(addresses().detail(pair.source(), moved, "transfer-empty-read2").isDefault());
    }

    @Test void noSourceAddressesStillRecordsAStableBatch() {
        var pair = request(); address(pair.target(), "transfer-only-target");
        assertEquals(0, tx(() -> transfer().transfer(pair.id())));
        assertEquals(0, tx(() -> transfer().transfer(pair.id())));
        assertEquals(0, tx(() -> transfer().rollback(pair.id())));
        assertEquals(1, count("nail_consumer_merge_address_batch"));
    }

    @Test void changedTargetAddressPreventsRollbackWithoutOverwritingEitherOwnersData() {
        var pair = request(); var kept = address(pair.target(), "transfer-kept-original"); var moved = address(pair.source(), "transfer-moved-original");
        tx(() -> transfer().transfer(pair.id()));
        addresses().update(pair.target(), kept, details("用户后续修改"), false, 0, "transfer-kept-updated");
        assertThrows(NailBusinessException.class, () -> tx(() -> transfer().rollback(pair.id())));
        assertEquals("用户后续修改", addresses().detail(pair.target(), kept, "transfer-read-updated").details().street());
        assertEquals("transfer-moved-original", addresses().detail(pair.target(), moved, "transfer-read-moved1").details().street());
        assertTrue(addresses().list(pair.source().consumerId()).isEmpty());
        assertEquals("APPLIED", jdbc.queryForObject("SELECT status FROM nail_consumer_merge_address_batch", String.class));
    }

    @Test void movedAddressDeletionOrAdditionalAddressCannotBeSilentlyReverted() {
        var pair = request(); var moved = address(pair.source(), "transfer-to-delete1");
        tx(() -> transfer().transfer(pair.id()));
        address(pair.target(), "transfer-added-later");
        assertThrows(NailBusinessException.class, () -> tx(() -> transfer().rollback(pair.id())));
        addresses().delete(pair.target(), moved, 1, "transfer-moved-delete");
        assertThrows(NailBusinessException.class, () -> tx(() -> transfer().rollback(pair.id())));
        assertEquals("", ciphertext(moved));
    }

    @Test void corruptedCipherAndOuterAuditFailureRollbackAllMovesAndEvidence() {
        var pair = request(); var first = address(pair.source(), "transfer-cipher-first"); var second = address(pair.source(), "transfer-cipher-second");
        String originalFirst = ciphertext(first), originalSecond = ciphertext(second);
        jdbc.update("UPDATE nail_consumer_address SET payload_cipher='invalid' WHERE id=?", second);
        assertThrows(IllegalStateException.class, () -> tx(() -> transfer().transfer(pair.id())));
        assertEquals(originalFirst, ciphertext(first)); assertEquals(0, count("nail_consumer_merge_address_batch"));
        jdbc.update("UPDATE nail_consumer_address SET payload_cipher=? WHERE id=?", originalSecond, second);
        assertThrows(IllegalStateException.class, () -> tx(() -> { transfer().transfer(pair.id()); throw new IllegalStateException("Audit unavailable"); }));
        assertEquals(0, count("nail_consumer_merge_address_item")); assertEquals(2, addresses().list(pair.source().consumerId()).size());
        assertEquals(originalFirst, ciphertext(first));
    }

    @Test void capacityAndTransactionBoundaryAreEnforced() {
        var pair = request();
        assertThrows(IllegalTransactionStateException.class, () -> transfer().transfer(pair.id()));
        assertThrows(IllegalTransactionStateException.class, () -> transfer().rollback(pair.id()));
        for (int i=0; i<20; i++) address(pair.target(), "transfer-capacity-" + i);
        address(pair.source(), "transfer-capacity-extra");
        assertThrows(NailBusinessException.class, () -> tx(() -> transfer().transfer(pair.id())));
        assertEquals(0, count("nail_consumer_merge_address_batch"));
    }

    @Test void concurrentTransferReplaysOneBatchAndNeverEncryptsTwice() throws Exception {
        var pair = request(); var moved = address(pair.source(), "transfer-concurrent-1");
        var executor = Executors.newFixedThreadPool(2);
        try {
            var calls = List.<Callable<Integer>>of(() -> tx(() -> transfer().transfer(pair.id())), () -> tx(() -> transfer().transfer(pair.id())));
            for (var result : executor.invokeAll(calls)) assertEquals(1, result.get(10, TimeUnit.SECONDS));
        } finally { executor.shutdownNow(); }
        assertEquals(1, addresses().detail(pair.target(), moved, "transfer-concurrent-read").version());
        assertEquals(1, count("nail_consumer_merge_address_batch"));
    }

    @Test void unfinishedTransferBlocksDeletionForBothOwnersEvenAfterRequestExpires() {
        var pair = request(); address(pair.source(), "transfer-privacy-source");
        tx(() -> transfer().transfer(pair.id()));
        jdbc.update("UPDATE nail_consumer_merge_request SET expires_at=UTC_TIMESTAMP(3)-INTERVAL 1 SECOND WHERE id=?", pair.id());
        context.getBean(ConsumerMergeRequestService.class).expireRequest(pair.id());
        var privacy = context.getBean(ConsumerMergePrivacyContributor.class);
        for (var owner : List.of(pair.target().consumerId(), pair.source().consumerId())) {
            assertEquals(List.of("IDENTITY_MERGE_TRANSFER_REVIEW"), tx(() -> privacy.deletionBlockers(owner)));
            assertEquals(0, tx(() -> privacy.erase(owner)).get("addressTransferEvidence"));
        }
        assertEquals(1, count("nail_consumer_merge_address_item"));
    }

    @Test void closedTransferEvidenceIsErasedAtomicallyWithoutDeletingRestoredAddresses() {
        var pair = request(); var moved = address(pair.source(), "transfer-privacy-restored");
        tx(() -> transfer().transfer(pair.id()));
        tx(() -> transfer().rollback(pair.id()));
        context.getBean(ConsumerMergeRequestService.class).cancel(pair.target(), pair.id(), 0, "transfer-privacy-cancel");
        var privacy = context.getBean(ConsumerMergePrivacyContributor.class);
        assertTrue(tx(() -> privacy.deletionBlockers(pair.source().consumerId())).isEmpty());
        assertThrows(IllegalStateException.class, () -> tx(() -> {
            privacy.erase(pair.source().consumerId());
            throw new IllegalStateException("Other privacy contributor failed");
        }));
        assertEquals(1, count("nail_consumer_merge_address_item"));
        assertEquals(1, tx(() -> privacy.erase(pair.source().consumerId())).get("addressTransferEvidence"));
        assertEquals(0, tx(() -> privacy.erase(pair.source().consumerId())).get("addressTransferEvidence"));
        assertEquals(1, count("nail_consumer_merge_address_batch"));
        assertEquals("transfer-privacy-restored", addresses().detail(pair.source(), moved, "transfer-privacy-read").details().street());
    }
}
