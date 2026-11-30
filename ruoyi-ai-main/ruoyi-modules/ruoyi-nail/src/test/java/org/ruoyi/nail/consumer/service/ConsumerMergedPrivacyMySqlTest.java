package org.ruoyi.nail.consumer.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.ruoyi.nail.consumer.domain.AgreementType;
import org.ruoyi.nail.consumer.dto.AddressDetails;
import org.ruoyi.nail.consumer.merge.*;
import org.ruoyi.nail.consumer.privacy.*;
import org.ruoyi.nail.consumer.security.ConsumerDataCipher;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

@Tag("dev")
@EnabledIfSystemProperty(named="nail.test.mysql", matches="true")
class ConsumerMergedPrivacyMySqlTest extends ConsumerMySqlTestSupport {
    private record Pair(ConsumerPrincipal target, ConsumerPrincipal source, Long id, Long historicalExport) { }
    private ConsumerPrivacyService privacy() { return context.getBean(ConsumerPrivacyService.class); }
    private ConsumerPrivacyProcessor processor() { return context.getBean(ConsumerPrivacyProcessor.class); }
    private ConsumerMergeExecutionService execution() { return context.getBean(ConsumerMergeExecutionService.class); }
    private Pair merged() {
        var target = new ConsumerPrincipal(service.login("tenant-a", List.of(phone("13800000001")), "history-login-target", "network").getId(), "tenant-a", "h5");
        var source = new ConsumerPrincipal(service.login("tenant-a", List.of(phone("13800000002")), "history-login-source", "network").getId(), "tenant-a", "h5");
        context.getBean(ConsumerConsentService.class).withdraw(source, AgreementType.HAND_PHOTO, "history-consent-source", new ConsumerConsentService.Evidence("127.0.0.1", "history-agent"));
        context.getBean(ConsumerAddressService.class).create(source,
            new AddressDetails("历史收件人", "13800000002", "湖南省", "长沙市", "岳麓区", "历史地址", "410000"), true, "history-address-source");
        Long historicalExport = Long.valueOf(privacy().submit(source, ConsumerPrivacyService.RequestType.EXPORT, "历史导出原因", "history-export-source").request().id());
        processor().process(historicalExport);
        var proofs = context.getBean(ConsumerMergeProofService.class); var cipher = context.getBean(ConsumerDataCipher.class);
        var a = proofs.issue(target, "PHONE", List.of(phone("13800000001")), "history-proof-target", cipher.fingerprint("test", "a"), "network");
        var b = proofs.issue(target, "PHONE", List.of(phone("13800000002")), "history-proof-source", cipher.fingerprint("test", "b"), "network");
        Long id = Long.valueOf(context.getBean(ConsumerMergeRequestService.class).open(target, a.proofToken(), b.proofToken(), "history-open-request").id());
        String digest = context.getBean(ConsumerMergeAssessmentService.class).assess("tenant-a", id).digest();
        execution().execute("tenant-a", 100L, id, 0, digest, "history-execute-request");
        return new Pair(new ConsumerPrincipal(target.consumerId(), "tenant-a", "h5", 1), source, id, historicalExport);
    }
    private ConsumerPrivacyService.Submission delete(Pair pair) {
        var request = privacy().submit(pair.target(), ConsumerPrivacyService.RequestType.DELETE, "删除全部历史账号", "history-delete-request");
        privacy().review("tenant-a", Long.valueOf(request.request().id()), 100L, ConsumerPrivacyService.ReviewDecision.APPROVE,
            ConsumerPrivacyService.ReviewReason.VERIFIED_USER_REQUEST, "history-delete-approve");
        return request;
    }

    @Test void exportIncludesOriginalConsentOwnerWithoutGrantingConsentToTarget() throws Exception {
        var pair = merged();
        Long id = Long.valueOf(privacy().submit(pair.target(), ConsumerPrivacyService.RequestType.EXPORT, "合并后导出", "history-export-target").request().id());
        processor().process(id);
        var data = context.getBean(ObjectMapper.class).readTree(new String(privacy().download(pair.target(), id, "history-export-download"), StandardCharsets.UTF_8));
        assertEquals("2", data.path("schemaVersion").asText());
        var historical = data.path("data").path("mergedAccounts").path(pair.source().consumerId().toString());
        assertEquals(1, historical.path("consumer").path("consents").size());
        assertEquals(0, data.path("data").path("consumer").path("consents").size());
        assertEquals(1, data.path("data").path("consumer").path("addresses").size());
        assertThrows(NailBusinessException.class, () -> privacy().download(pair.source(), id, "history-export-stranger"));
        assertEquals("APPLIED", jdbc.queryForObject("SELECT status FROM nail_consumer_merge_execution", String.class));
    }

    @Test void deletionErasesBothAccountsHistoricalExportsAndMigrationEvidence() {
        var pair = merged(); var request = delete(pair); Long id = Long.valueOf(request.request().id());
        processor().process(id); processor().process(id);
        assertEquals("COMPLETED", privacy().receipt(id, request.receiptToken()).status());
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM nail_consumer WHERE status='DELETED' AND session_epoch=2", Integer.class));
        assertEquals(0, count("nail_consumer_identity")); assertEquals(0, count("nail_consumer_tenant"));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM nail_consumer_address WHERE payload_cipher<>''", Integer.class));
        assertNull(jdbc.queryForObject("SELECT result_cipher FROM nail_consumer_data_request WHERE id=?", String.class, pair.historicalExport()));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM nail_consumer_consent WHERE network_cipher<>'' OR user_agent<>''", Integer.class));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM nail_consumer_login_log WHERE network_hash<>''", Integer.class));
        assertEquals(0, count("nail_consumer_merge_identity_item")); assertEquals(0, count("nail_consumer_merge_membership_item"));
        assertEquals(0, count("nail_consumer_merge_address_item")); assertEquals(0, count("nail_consumer_merge_proof_identity"));
        assertEquals("ERASED", jdbc.queryForObject("SELECT status FROM nail_consumer_merge_execution", String.class));
        assertThrows(NailBusinessException.class, () -> execution().rollback("tenant-a", 100L, pair.id(), 1,
            ConsumerMergeExecutionService.RollbackReason.USER_DISPUTE, "history-rollback-erased"));
    }

    @Test void retentionOnHistoricalOwnerBlocksDeletionOfEntireMergedAccount() {
        var pair = merged(); var request = delete(pair); Long id = Long.valueOf(request.request().id());
        context.getBean(TestContributor.class).blockOwner = pair.source().consumerId();
        processor().process(id);
        assertEquals("BLOCKED", privacy().get(pair.target().consumerId(), id).status());
        assertEquals("ORDER_ACTIVE", privacy().get(pair.target().consumerId(), id).outcome());
        assertEquals(2, count("nail_consumer_identity"));
        assertEquals("APPLIED", jdbc.queryForObject("SELECT status FROM nail_consumer_merge_execution", String.class));
    }

    @Test void historicalDomainFailureRestoresBothAccountsAndClosedEvidenceBeforeRetry() {
        var pair = merged(); var request = delete(pair); Long id = Long.valueOf(request.request().id());
        context.getBean(TestContributor.class).failErasureOwner = pair.source().consumerId();
        assertThrows(IllegalStateException.class, () -> processor().process(id));
        assertEquals(2, count("nail_consumer_identity")); assertEquals(1, count("nail_consumer_merge_address_item"));
        assertEquals("APPLIED", jdbc.queryForObject("SELECT status FROM nail_consumer_merge_execution", String.class));
        assertEquals("ACTIVE", service.requireActive(pair.target().consumerId()).getStatus());
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM nail_consumer WHERE status='MERGED'", Integer.class));
        assertEquals("QUEUED", privacy().get(pair.target().consumerId(), id).status());
        context.getBean(TestContributor.class).failErasureOwner = null;
        processor().process(id);
        assertEquals("COMPLETED", privacy().receipt(id, request.receiptToken()).status());
    }

    @Test void incompleteExecutionCannotExportOrEraseHistoricalAccounts() {
        var pair = merged();
        jdbc.update("UPDATE nail_consumer_merge_identity_batch SET status='ROLLED_BACK'");
        Long id = Long.valueOf(privacy().submit(pair.target(), ConsumerPrivacyService.RequestType.EXPORT, "导出", "history-incomplete-export").request().id());
        assertThrows(IllegalStateException.class, () -> processor().process(id));
        assertFalse(privacy().get(pair.target().consumerId(), id).downloadReady());
        assertEquals(2, count("nail_consumer_identity"));
    }
}
