package org.ruoyi.nail.consumer.service;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.ruoyi.nail.consumer.dto.AddressDetails;
import org.ruoyi.nail.consumer.merge.ConsumerMergeAssessmentService;
import org.ruoyi.nail.consumer.merge.ConsumerMergeProofService;
import org.ruoyi.nail.consumer.merge.ConsumerMergeRequestService;
import org.ruoyi.nail.consumer.privacy.ConsumerPrivacyService;
import org.ruoyi.nail.consumer.security.ConsumerDataCipher;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.ruoyi.nail.consumer.merge.ConsumerMergeAssessmentService.Blocker.*;

@Tag("dev")
@EnabledIfSystemProperty(named="nail.test.mysql", matches="true")
class ConsumerMergeAssessmentMySqlTest extends ConsumerMySqlTestSupport {
    private record Pair(ConsumerPrincipal target, ConsumerPrincipal source, Long requestId) { }
    private Pair request() {
        var target = new ConsumerPrincipal(service.login("tenant-a", List.of(phone("13800000001")), "assessment-login-001", "network").getId(), "tenant-a", "h5");
        var source = new ConsumerPrincipal(service.login("tenant-a", List.of(phone("13800000002")), "assessment-login-002", "network").getId(), "tenant-a", "h5");
        var proofs = context.getBean(ConsumerMergeProofService.class);
        var cipher = context.getBean(ConsumerDataCipher.class);
        var a = proofs.issue(target, "PHONE", List.of(phone("13800000001")), "assessment-proof-001", cipher.fingerprint("test", "a"), "network");
        var b = proofs.issue(target, "PHONE", List.of(phone("13800000002")), "assessment-proof-002", cipher.fingerprint("test", "b"), "network");
        var request = context.getBean(ConsumerMergeRequestService.class).open(target, a.proofToken(), b.proofToken(), "assessment-open-001");
        return new Pair(target, source, Long.valueOf(request.id()));
    }
    private ConsumerMergeAssessmentService.Assessment assess(Pair pair) {
        return context.getBean(ConsumerMergeAssessmentService.class).assess("tenant-a", pair.requestId());
    }
    private void address(ConsumerPrincipal owner, String request) {
        context.getBean(ConsumerAddressService.class).create(owner,
            new AddressDetails("李测试", "13800000001", "湖南省", "长沙市", "岳麓区", "秘密门牌", "410000"), false, request);
    }

    @Test void assessmentIsMinimalTenantScopedAndNeverMovesOrDecryptsData() {
        var pair = request(); address(pair.source(), "assessment-address-1");
        var result = assess(pair);
        assertTrue(result.eligible()); assertTrue(result.blockers().isEmpty());
        assertEquals(1, result.source().identities()); assertEquals(1, result.source().addresses());
        assertEquals(0, result.target().addresses());
        assertEquals(result.digest(), assess(pair).digest());
        assertFalse(result.toString().contains("秘密门牌")); assertFalse(result.toString().contains("13800000001"));
        assertEquals(0, count("nail_consumer_data_access"));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM nail_consumer_address WHERE consumer_id=?", Integer.class, pair.source().consumerId()));
        assertThrows(NailBusinessException.class, () -> context.getBean(ConsumerMergeAssessmentService.class).assess("tenant-b", pair.requestId()));
        assertEquals("PENDING_REVIEW", context.getBean(ConsumerMergeRequestService.class).review("tenant-a", pair.requestId()).status());
    }

    @Test void committedActivityInvalidatesEarlierDigestWhileIdempotentReplayDoesNot() {
        var pair = request(); String before = assess(pair).digest();
        address(pair.source(), "assessment-address-1"); String changed = assess(pair).digest();
        assertNotEquals(before, changed);
        address(pair.source(), "assessment-address-1"); assertEquals(changed, assess(pair).digest());
        service.login("tenant-a", List.of(phone("13800000001")), "assessment-relogin-1", "network");
        assertNotEquals(changed, assess(pair).digest());
    }

    @Test void privacyRequestsAndCombinedAddressLimitBlockProcessing() {
        var pair = request();
        for (int i = 0; i < 20; i++) address(pair.target(), "assessment-address-" + i);
        address(pair.source(), "assessment-source-1");
        context.getBean(ConsumerPrivacyService.class).submit(pair.source(), ConsumerPrivacyService.RequestType.DELETE, "本人删除", "assessment-delete-1");
        var result = assess(pair);
        assertFalse(result.eligible());
        assertTrue(result.blockers().containsAll(List.of(PRIVACY_REQUEST_UNRESOLVED, ADDRESS_CAPACITY_EXCEEDED)));
        assertEquals(21, result.target().addresses() + result.source().addresses());
    }

    @Test void staleProofGenerationOwnershipExpiryAndStateHaveDistinctBlockers() {
        var pair = request();
        jdbc.update("UPDATE nail_consumer SET session_epoch=session_epoch+1,status='DISABLED' WHERE id=?", pair.source().consumerId());
        jdbc.update("UPDATE nail_consumer_identity SET consumer_id=? WHERE consumer_id=?", pair.target().consumerId(), pair.source().consumerId());
        jdbc.update("UPDATE nail_consumer_merge_request SET status='CANCELLED',expires_at=UTC_TIMESTAMP(3)-INTERVAL 1 SECOND WHERE id=?", pair.requestId());
        var result = assess(pair);
        assertFalse(result.eligible());
        assertTrue(result.blockers().containsAll(List.of(ACCOUNT_UNAVAILABLE, SESSION_GENERATION_CHANGED,
            VERIFIED_IDENTITY_CHANGED, VERIFICATION_EXPIRED, REQUEST_NOT_PENDING)));
    }
}
