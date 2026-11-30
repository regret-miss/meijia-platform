package org.ruoyi.nail.consumer.service;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.ruoyi.nail.consumer.dto.AddressDetails;
import org.ruoyi.nail.consumer.privacy.ConsumerPrivacyService;
import org.ruoyi.nail.consumer.privacy.ConsumerPrivacyProcessor;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.IntStream;
import static org.junit.jupiter.api.Assertions.*;

@Tag("dev")
@EnabledIfSystemProperty(named = "nail.test.mysql", matches = "true")
class ConsumerAddressPrivacyMySqlTest extends ConsumerMySqlTestSupport {
    private ConsumerPrincipal owner(String phone) {
        return new ConsumerPrincipal(service.login("tenant-a", List.of(phone(phone)), "fixture-login-0001", "network").getId(), "tenant-a", "h5");
    }
    private ConsumerAddressService addresses() { return context.getBean(ConsumerAddressService.class); }
    private ConsumerPrivacyService privacy() { return context.getBean(ConsumerPrivacyService.class); }
    private ConsumerPrivacyProcessor processor() { return context.getBean(ConsumerPrivacyProcessor.class); }
    private static AddressDetails details(String street) { return new AddressDetails("李测试", "13800000001", "湖南省", "长沙市", "岳麓区", street, "410000"); }
    private static Long id(ConsumerMutationService.Receipt receipt) { return Long.valueOf(receipt.resourceId()); }

    @Test void addressesAreEncryptedMaskedOwnedAndAudited() {
        var owner = owner("13800000001");
        var stranger = owner("13800000002");
        var created = addresses().create(owner, details("测试路秘密门牌88号"), false, "address-create-0001");
        String stored = jdbc.queryForObject("SELECT payload_cipher FROM nail_consumer_address WHERE id = ?", String.class, id(created));
        assertFalse(stored.contains("秘密门牌")); assertFalse(stored.contains("13800000001"));
        var listed = addresses().list(owner.consumerId());
        assertEquals("李**", listed.get(0).recipient());
        assertEquals("138****0001", listed.get(0).phone());
        assertTrue(listed.get(0).isDefault());
        assertTrue(addresses().list(stranger.consumerId()).isEmpty());
        assertThrows(NailBusinessException.class, () -> addresses().detail(stranger, id(created), "address-read-0001"));
        assertEquals(0, count("nail_consumer_data_access"));
        assertEquals("测试路秘密门牌88号", addresses().detail(owner, id(created), "address-read-0002").details().street());
        assertEquals(1, count("nail_consumer_data_access"));
    }

    @Test void repeatedCreateAndDeleteReturnReceiptsWithoutRestoringDeletedData() {
        var owner = owner("13800000001");
        var created = addresses().create(owner, details("旧地址"), true, "address-create-0001");
        assertEquals(created, addresses().create(owner, details("旧地址"), true, "address-create-0001"));
        assertEquals(1, count("nail_consumer_address"));
        assertThrows(NailBusinessException.class, () -> addresses().create(owner, details("其他地址"), true, "address-create-0001"));
        var deleted = addresses().delete(owner, id(created), 0, "address-delete-0001");
        assertEquals(deleted, addresses().delete(owner, id(created), 0, "address-delete-0001"));
        assertEquals(created, addresses().create(owner, details("旧地址"), true, "address-create-0001"));
        assertTrue(addresses().list(owner.consumerId()).isEmpty());
        assertEquals("", jdbc.queryForObject("SELECT payload_cipher FROM nail_consumer_address WHERE id = ?", String.class, id(created)));
    }

    @Test void defaultsAndVersionsRemainConsistentDuringConcurrentCreates() throws Exception {
        var owner = owner("13800000001");
        var executor = Executors.newFixedThreadPool(6);
        try {
            var tasks = IntStream.range(0, 12).<Callable<ConsumerMutationService.Receipt>>mapToObj(i -> () ->
                addresses().create(owner, details("地址" + i), true, "address-parallel-" + i)).toList();
            for (var future : executor.invokeAll(tasks)) future.get(15, TimeUnit.SECONDS);
        } finally { executor.shutdownNow(); }
        assertEquals(12, addresses().list(owner.consumerId()).size());
        assertEquals(1, addresses().list(owner.consumerId()).stream().filter(ConsumerAddressService.MaskedAddress::isDefault).count());
        var current = addresses().list(owner.consumerId()).get(0);
        addresses().delete(owner, Long.valueOf(current.id()), current.version(), "address-delete-last");
        assertEquals(1, addresses().list(owner.consumerId()).stream().filter(ConsumerAddressService.MaskedAddress::isDefault).count());
        var replacement = addresses().list(owner.consumerId()).get(0);
        assertThrows(NailBusinessException.class, () -> addresses().update(owner, Long.valueOf(replacement.id()),
            details("过期更新"), true, replacement.version() - 1, "address-stale-update"));
    }

    @Test void addressLimitAndCrossOwnerMutationCannotBeBypassed() {
        var owner = owner("13800000001");
        var stranger = owner("13800000002");
        var first = addresses().create(owner, details("地址1"), false, "address-limit-0000");
        for (int i = 1; i < 20; i++) addresses().create(owner, details("地址" + i), false, "address-limit-000" + i);
        assertEquals(NailErrorCode.CONSUMER_ADDRESS_LIMIT, assertThrows(NailBusinessException.class,
            () -> addresses().create(owner, details("地址21"), false, "address-limit-0021")).getErrorCode());
        assertThrows(NailBusinessException.class, () -> addresses().update(stranger, id(first), details("越权"), false, 0, "address-other-update"));
        assertThrows(NailBusinessException.class, () -> addresses().delete(stranger, id(first), 0, "address-other-delete"));
        assertEquals(20, addresses().list(owner.consumerId()).size());
    }

    @Test void exportIsAsyncEncryptedPrivateAndExpires() {
        var owner = owner("13800000009");
        var stranger = owner("13800000002");
        addresses().create(owner, details("只属于我的地址"), true, "address-create-0001");
        var submission = privacy().submit(owner, ConsumerPrivacyService.RequestType.EXPORT, "请求导出", "privacy-export-0001");
        Long id = Long.valueOf(submission.request().id());
        assertEquals("QUEUED", submission.request().status());
        assertFalse(submission.request().downloadReady());
        assertEquals(submission.receiptToken(), privacy().submit(owner, ConsumerPrivacyService.RequestType.EXPORT, "请求导出", "privacy-export-0001").receiptToken());
        processor().process(id);
        assertTrue(privacy().get(owner.consumerId(), id).downloadReady());
        String encrypted = jdbc.queryForObject("SELECT result_cipher FROM nail_consumer_data_request WHERE id = ?", String.class, id);
        assertFalse(encrypted.contains("只属于我的地址"));
        String exported = new String(privacy().download(owner, id, "privacy-download-0001"), StandardCharsets.UTF_8);
        assertTrue(exported.contains("只属于我的地址"));
        assertTrue(exported.contains("13800000009"));
        assertThrows(NailBusinessException.class, () -> privacy().download(stranger, id, "privacy-download-0002"));
        assertThrows(NailBusinessException.class, () -> privacy().get(stranger.consumerId(), id));
        assertThrows(NailBusinessException.class, () -> privacy().receipt(id, "invalid"));
        assertEquals("COMPLETED", privacy().receipt(id, submission.receiptToken()).status());
        jdbc.update("UPDATE nail_consumer_data_request SET result_expires = UTC_TIMESTAMP(3) - INTERVAL 1 SECOND WHERE id = ?", id);
        assertThrows(NailBusinessException.class, () -> privacy().download(owner, id, "privacy-download-0003"));
        processor().expire();
        assertEquals("EXPIRED", privacy().get(owner.consumerId(), id).status());
        assertNull(jdbc.queryForObject("SELECT result_cipher FROM nail_consumer_data_request WHERE id = ?", String.class, id));
    }

    @Test void deletionRequiresApprovalAndStopsAtAnyRetentionBlocker() {
        var owner = owner("13800000001");
        addresses().create(owner, details("待保留的地址"), true, "address-create-0001");
        var request = privacy().submit(owner, ConsumerPrivacyService.RequestType.DELETE, "销户", "privacy-delete-0001");
        Long id = Long.valueOf(request.request().id());
        processor().process(id);
        assertEquals("APPLIED", privacy().get(owner.consumerId(), id).status());
        assertEquals("ACTIVE", service.requireActive(owner.consumerId()).getStatus());
        assertThrows(NailBusinessException.class, () -> privacy().review("tenant-b", id, 9L,
            ConsumerPrivacyService.ReviewDecision.APPROVE, ConsumerPrivacyService.ReviewReason.VERIFIED_USER_REQUEST, "privacy-review-0001"));
        approve(id, "privacy-review-0001");
        context.getBean(TestContributor.class).block = true;
        processor().process(id);
        assertEquals("BLOCKED", privacy().get(owner.consumerId(), id).status());
        assertEquals("ORDER_ACTIVE", privacy().get(owner.consumerId(), id).outcome());
        assertEquals(1, addresses().list(owner.consumerId()).size());
        context.getBean(TestContributor.class).block = false;
        approve(id, "privacy-review-0002");
        processor().process(id);
        assertEquals("COMPLETED", privacy().receipt(id, request.receiptToken()).status());
        assertThrows(NailBusinessException.class, () -> service.requireActive(owner.consumerId()));
        assertTrue(addresses().list(owner.consumerId()).isEmpty());
        assertEquals(0, count("nail_consumer_identity"));
        assertEquals(0, count("nail_consumer_tenant"));
        assertEquals("", jdbc.queryForObject("SELECT reason_cipher FROM nail_consumer_data_request WHERE id = ?", String.class, id));
        assertNotEquals(owner.consumerId(), owner("13800000001").consumerId());
    }

    @Test void failureInLaterDomainRollsBackEarlierErasureAndRetriesSafely() {
        var owner = owner("13800000001");
        addresses().create(owner, details("事务保护的地址"), true, "address-create-0001");
        Long id = Long.valueOf(privacy().submit(owner, ConsumerPrivacyService.RequestType.DELETE, "销户", "privacy-delete-0001").request().id());
        approve(id, "privacy-review-0001");
        context.getBean(TestContributor.class).failErasure = true;
        assertThrows(IllegalStateException.class, () -> processor().process(id));
        assertEquals("ACTIVE", service.requireActive(owner.consumerId()).getStatus());
        assertEquals(1, addresses().list(owner.consumerId()).size());
        assertEquals(1, count("nail_consumer_identity"));
        processor().recordFailure(id);
        assertEquals(1, jdbc.queryForObject("SELECT attempts FROM nail_consumer_data_request WHERE id = ?", Integer.class, id));
        context.getBean(TestContributor.class).failErasure = false;
        jdbc.update("UPDATE nail_consumer_data_request SET next_attempt = UTC_TIMESTAMP(3) - INTERVAL 1 SECOND WHERE id = ?", id);
        processor().process(id);
        assertEquals("COMPLETED", privacy().get(owner.consumerId(), id).status());
    }

    @Test void invalidRequestTypeDoesNotFallThroughToAccountErasure() {
        var owner = owner("13800000001");
        Long id = Long.valueOf(privacy().submit(owner, ConsumerPrivacyService.RequestType.EXPORT, "导出", "privacy-export-0001").request().id());
        jdbc.update("UPDATE nail_consumer_data_request SET request_type = 'UNKNOWN' WHERE id = ?", id);
        assertThrows(IllegalStateException.class, () -> processor().process(id));
        assertEquals("ACTIVE", service.requireActive(owner.consumerId()).getStatus());
        assertEquals(1, count("nail_consumer_identity"));
    }

    @Test void reviewReasonAccessIsAuditedAndDecisionReplayCannotChangeItsMeaning() {
        var owner = owner("13800000001");
        Long id = Long.valueOf(privacy().submit(owner, ConsumerPrivacyService.RequestType.DELETE, "个人请求原因", "privacy-delete-0001").request().id());
        assertThrows(NailBusinessException.class, () -> privacy().reviewDetail("tenant-b", id, 9L, "privacy-reason-read1"));
        assertEquals("个人请求原因", privacy().reviewDetail("tenant-a", id, 9L, "privacy-reason-read2").reason());
        assertEquals(1, count("nail_consumer_data_access"));
        approve(id, "privacy-review-0001");
        approve(id, "privacy-review-0001");
        assertThrows(NailBusinessException.class, () -> privacy().review("tenant-a", id, 9L,
            ConsumerPrivacyService.ReviewDecision.REJECT, ConsumerPrivacyService.ReviewReason.USER_WITHDREW_REQUEST, "privacy-review-0001"));
        assertEquals("QUEUED", privacy().get(owner.consumerId(), id).status());
    }

    @Test void deletionRevokesEarlierExportsAndStatusReceiptsAlsoExpire() {
        var owner = owner("13800000001");
        var exported = privacy().submit(owner, ConsumerPrivacyService.RequestType.EXPORT, "原导出原因", "privacy-export-0001");
        Long exportId = Long.valueOf(exported.request().id());
        processor().process(exportId);
        var deleted = privacy().submit(owner, ConsumerPrivacyService.RequestType.DELETE, "销户", "privacy-delete-0001");
        Long id = Long.valueOf(deleted.request().id());
        approve(id, "privacy-review-0001");
        processor().process(id);
        assertThrows(NailBusinessException.class, () -> privacy().download(owner, exportId, "privacy-download-0001"));
        assertNull(jdbc.queryForObject("SELECT result_cipher FROM nail_consumer_data_request WHERE id = ?", String.class, exportId));
        jdbc.update("UPDATE nail_consumer_data_request SET receipt_expires = UTC_TIMESTAMP(3) - INTERVAL 1 SECOND WHERE id = ?", id);
        processor().expire();
        assertThrows(NailBusinessException.class, () -> privacy().receipt(id, deleted.receiptToken()));
        assertNull(jdbc.queryForObject("SELECT receipt_cipher FROM nail_consumer_data_request WHERE id = ?", String.class, id));
    }

    @Test void deletionDoesNotRequireAnExportAndKeepsOnlyCountEvidence() {
        var owner = owner("13800000001");
        Long id = Long.valueOf(privacy().submit(owner, ConsumerPrivacyService.RequestType.DELETE, "销户", "privacy-delete-0001").request().id());
        approve(id, "privacy-review-0001");
        context.getBean(TestContributor.class).failExport = true;
        processor().process(id);
        assertEquals("COMPLETED", privacy().get(owner.consumerId(), id).status());
        assertThrows(NailBusinessException.class, () -> service.requireActive(owner.consumerId()));
        assertNotNull(jdbc.queryForObject("SELECT result_hash FROM nail_consumer_data_request WHERE id = ?", String.class, id));
        assertFalse(privacy().get(owner.consumerId(), id).outcome().contains("13800000001"));
    }

    @Test void repeatedFailuresStopAtFiveAndNeedExplicitReviewToResume() {
        var owner = owner("13800000001");
        Long id = Long.valueOf(privacy().submit(owner, ConsumerPrivacyService.RequestType.EXPORT, "导出", "privacy-export-0001").request().id());
        for (int attempt = 0; attempt < 7; attempt++) processor().recordFailure(id);
        assertEquals("FAILED", privacy().get(owner.consumerId(), id).status());
        assertEquals(5, jdbc.queryForObject("SELECT attempts FROM nail_consumer_data_request WHERE id = ?", Integer.class, id));
        processor().process(id);
        assertEquals("FAILED", privacy().get(owner.consumerId(), id).status());
        approve(id, "privacy-review-0001");
        processor().process(id);
        assertEquals("COMPLETED", privacy().get(owner.consumerId(), id).status());
    }

    private void approve(Long id, String requestId) {
        privacy().review("tenant-a", id, 9L, ConsumerPrivacyService.ReviewDecision.APPROVE,
            ConsumerPrivacyService.ReviewReason.VERIFIED_USER_REQUEST, requestId);
    }
}
