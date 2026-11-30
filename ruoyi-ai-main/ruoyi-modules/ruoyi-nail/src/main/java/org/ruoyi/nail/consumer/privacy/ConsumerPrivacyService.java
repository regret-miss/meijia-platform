package org.ruoyi.nail.consumer.privacy;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.consumer.domain.ConsumerPrivacyRequest;
import org.ruoyi.nail.consumer.mapper.ConsumerAccessMapper;
import org.ruoyi.nail.consumer.mapper.ConsumerPrivacyMapper;
import org.ruoyi.nail.consumer.security.ConsumerDataCipher;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.service.ConsumerMutationService;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.request.NailRequestIds;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Set;

@RequiredArgsConstructor
public class ConsumerPrivacyService {
    public enum RequestType { EXPORT, DELETE }
    public enum ReviewDecision { APPROVE, REJECT }
    public enum ReviewReason { VERIFIED_USER_REQUEST, IDENTITY_UNVERIFIED, LEGAL_RETENTION, USER_WITHDREW_REQUEST }
    private static final SecureRandom RANDOM = new SecureRandom();
    private final ConsumerPrivacyMapper mapper;
    private final ConsumerAccessMapper access;
    private final ConsumerMutationService mutations;
    private final ConsumerDataCipher cipher;

    public Submission submit(ConsumerPrincipal principal, RequestType type, String reason, String requestId) {
        var receipt = mutations.execute(principal, "PRIVACY_" + type.name(), requestId,
            cipher.fingerprint("privacy-request", type.name(), reason), () -> {
                if (mapper.openCount(principal.consumerId(), type.name()) > 0) {
                    throw new NailBusinessException(NailErrorCode.CONSUMER_PRIVACY_STATE_INVALID, "已有同类申请正在处理");
                }
                if (mapper.recentCount(principal.consumerId()) >= 5) throw new NailBusinessException(NailErrorCode.CONSUMER_RATE_LIMITED);
                var record = new ConsumerPrivacyRequest();
                record.setId(IdWorker.getId());
                record.setConsumerId(principal.consumerId());
                record.setTenantId(principal.tenantId());
                record.setRequestType(type.name());
                record.setStatus(type == RequestType.EXPORT ? "QUEUED" : "APPLIED");
                record.setReasonCipher(cipher.encrypt("privacy-reason:" + record.getId(), reason));
                byte[] bytes = new byte[32]; RANDOM.nextBytes(bytes);
                String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
                record.setReceiptHash(cipher.fingerprint("privacy-receipt", record.getId().toString(), token));
                record.setReceiptCipher(cipher.encrypt("privacy-receipt:" + record.getId(), token));
                record.setReceiptExpires(now().plusDays(7));
                mapper.insert(record);
                mapper.action(IdWorker.getId(), record.getId(), "CONSUMER", principal.consumerId(), "SUBMIT",
                    "USER_REQUEST", requestId, cipher.fingerprint("privacy-submit", type.name(), reason));
                return new ConsumerMutationService.Receipt(record.getId().toString(), 0);
            });
        var record = requireOwned(principal.consumerId(), Long.valueOf(receipt.resourceId()));
        String token = record.getReceiptCipher() != null && record.getReceiptExpires().isAfter(now())
            ? cipher.decrypt("privacy-receipt:" + record.getId(), record.getReceiptCipher()) : null;
        return new Submission(view(record), token);
    }

    public RequestView get(Long owner, Long id) { return view(requireOwned(owner, id)); }

    /** 本人隐私申请列表（不含原因/结果内容），最多 50 条。 */
    public List<RequestView> listMine(Long owner, int limit) {
        return mapper.listMine(owner, Math.min(Math.max(limit, 1), 50)).stream()
            .map(ConsumerPrivacyService::view).toList();
    }

    /** Only a minimal status receipt is available after account erasure; it never grants data download access. */
    public RequestView receipt(Long id, String token) {
        if (token == null || !token.matches("[A-Za-z0-9_-]{43}")) throw notFound();
        var request = mapper.find(id);
        if (request == null || !request.getReceiptExpires().isAfter(now())
            || !MessageDigest.isEqual(request.getReceiptHash().getBytes(StandardCharsets.US_ASCII),
                cipher.fingerprint("privacy-receipt", id.toString(), token).getBytes(StandardCharsets.US_ASCII))) throw notFound();
        return view(request);
    }

    @Transactional(rollbackFor = Exception.class)
    public byte[] download(ConsumerPrincipal principal, Long id, String requestId) {
        var record = requireOwned(principal.consumerId(), id);
        if (!"EXPORT".equals(record.getRequestType()) || !"COMPLETED".equals(record.getStatus())
            || record.getResultCipher() == null || record.getResultExpires() == null || !record.getResultExpires().isAfter(now())) {
            throw new NailBusinessException(NailErrorCode.CONSUMER_EXPORT_EXPIRED);
        }
        access.append(IdWorker.getId(), principal.consumerId(), principal.tenantId(), "CONSUMER", principal.consumerId(),
            "PRIVACY_EXPORT", id, "DOWNLOAD_OWN_EXPORT", requestId);
        return cipher.decrypt("privacy-export:" + id, record.getResultCipher()).getBytes(StandardCharsets.UTF_8);
    }

    public List<ReviewItem> reviewQueue(String tenant, Long after) {
        return mapper.reviewQueue(tenant, after == null ? 0L : after).stream()
            .map(request -> new ReviewItem(request.getConsumerId().toString(), view(request))).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public ReviewDetail reviewDetail(String tenant, Long id, Long operatorId, String requestId) {
        var request = mapper.find(id);
        if (request == null || tenant == null || !tenant.equals(request.getTenantId())) throw notFound();
        access.append(IdWorker.getId(), request.getConsumerId(), tenant, "STAFF", operatorId,
            "PRIVACY_REQUEST", id, "REVIEW_USER_REQUEST", requestId);
        String reason = request.getReasonCipher().isEmpty() ? "" : cipher.decrypt("privacy-reason:" + id, request.getReasonCipher());
        return new ReviewDetail(request.getConsumerId().toString(), reason, view(request));
    }

    @Transactional(rollbackFor = Exception.class)
    public RequestView review(String tenant, Long id, Long operatorId, ReviewDecision decision, ReviewReason reason, String requestId) {
        NailRequestIds.requireValid(requestId);
        var record = mapper.lock(id);
        if (record == null || tenant == null || !tenant.equals(record.getTenantId())) throw notFound();
        String hash = cipher.fingerprint("privacy-review", operatorId.toString(), decision.name(), reason.name());
        String previous = mapper.actionHash(id, requestId);
        if (previous != null) {
            if (!hash.equals(previous)) throw new NailBusinessException(NailErrorCode.REQUEST_ID_CONFLICT);
            return view(record);
        }
        if (!Set.of("APPLIED", "BLOCKED", "FAILED").contains(record.getStatus())) {
            throw new NailBusinessException(NailErrorCode.CONSUMER_PRIVACY_STATE_INVALID);
        }
        if (decision == ReviewDecision.APPROVE && reason != ReviewReason.VERIFIED_USER_REQUEST) {
            throw new NailBusinessException(NailErrorCode.CONSUMER_PRIVACY_STATE_INVALID, "批准前必须核验用户请求");
        }
        record.setStatus(decision == ReviewDecision.APPROVE ? "QUEUED" : "REJECTED");
        record.setOutcome(reason.name());
        record.setAttempts(0);
        record.setNextAttempt(now());
        if (decision == ReviewDecision.REJECT) record.setCompletedTime(now());
        if (mapper.update(record) != 1) throw new NailBusinessException(NailErrorCode.CONSUMER_VERSION_CONFLICT);
        mapper.action(IdWorker.getId(), id, "STAFF", operatorId, decision.name(), reason.name(), requestId, hash);
        return view(record);
    }

    private ConsumerPrivacyRequest requireOwned(Long owner, Long id) {
        var record = mapper.owned(owner, id);
        if (record == null) throw notFound();
        return record;
    }
    static LocalDateTime now() { return LocalDateTime.now(ZoneOffset.UTC); }
    static RequestView view(ConsumerPrivacyRequest request) {
        boolean ready = "EXPORT".equals(request.getRequestType()) && "COMPLETED".equals(request.getStatus())
            && request.getResultExpires() != null && request.getResultExpires().isAfter(now());
        return new RequestView(request.getId().toString(), request.getRequestType(), request.getStatus(), request.getOutcome(),
            ready, request.getCreateTime(), request.getCompletedTime(), request.getResultExpires());
    }
    private static NailBusinessException notFound() { return new NailBusinessException(NailErrorCode.CONSUMER_PRIVACY_NOT_FOUND); }
    public record RequestView(String id, String type, String status, String outcome, boolean downloadReady,
                              LocalDateTime requestedAt, LocalDateTime completedAt, LocalDateTime expiresAt) { }
    public record Submission(RequestView request, String receiptToken) {
        @Override public String toString() { return "PrivacySubmission[id=" + request.id() + "]"; }
    }
    public record ReviewItem(String consumerId, RequestView request) { }
    public record ReviewDetail(String consumerId, String reason, RequestView request) {
        @Override public String toString() { return "PrivacyReviewDetail[id=" + request.id() + "]"; }
    }
}
