package org.ruoyi.nail.consumer.privacy;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.ruoyi.nail.consumer.config.ConsumerProperties;
import org.ruoyi.nail.consumer.domain.ConsumerPrivacyRequest;
import org.ruoyi.nail.consumer.mapper.ConsumerAccessMapper;
import org.ruoyi.nail.consumer.mapper.ConsumerPrivacyMapper;
import org.ruoyi.nail.consumer.security.ConsumerDataCipher;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Database-only worker. Transaction rollback makes a crashed export/erase safe to retry. */
public class ConsumerPrivacyProcessor {
    private final ConsumerPrivacyMapper mapper;
    private final ConsumerPrivacyScopeService scopes;
    private final ConsumerAccessMapper access;
    private final ConsumerDataCipher cipher;
    private final ObjectMapper json;
    private final ConsumerProperties properties;
    private final List<ConsumerDataContributor> contributors;

    public ConsumerPrivacyProcessor(ConsumerPrivacyMapper mapper, ConsumerAccessMapper access,
        ConsumerDataCipher cipher, ObjectMapper json, ConsumerProperties properties, List<ConsumerDataContributor> contributors,
        ConsumerPrivacyScopeService scopes) {
        this.mapper = mapper; this.access = access; this.cipher = cipher;
        this.json = json; this.properties = properties;
        this.scopes = scopes;
        this.contributors = contributors.stream().sorted(Comparator.comparing(ConsumerDataContributor::domain)).toList();
        Set<String> domains = contributors.stream().map(ConsumerDataContributor::domain).collect(Collectors.toSet());
        if (domains.size() != contributors.size() || !domains.containsAll(Set.of("consumer", "consumer-merge"))
            || !domains.containsAll(properties.getPrivacyRequiredDomains())
            || domains.stream().anyMatch(domain -> !domain.matches("[a-z][a-z0-9-]{0,39}"))) {
            throw new IllegalArgumentException("Missing or duplicated consumer privacy contributor");
        }
        if (properties.getPrivacyExportHours() < 1 || properties.getPrivacyExportHours() > 168) {
            throw new IllegalArgumentException("Consumer export lifetime must be between 1 hour and 7 days");
        }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void process(Long id) {
        var snapshot = mapper.find(id);
        if (snapshot == null) return;
        var scope = scopes.lock(snapshot.getConsumerId());
        var owner = scope.accounts().get(snapshot.getConsumerId());
        var request = mapper.lock(id);
        if (!"QUEUED".equals(request.getStatus()) || request.getNextAttempt().isAfter(ConsumerPrivacyService.now())) return;
        if (!Set.of("EXPORT", "DELETE").contains(request.getRequestType())) {
            throw new IllegalStateException("Unknown privacy request type");
        }
        if (owner == null || !"ACTIVE".equals(owner.getStatus())) {
            finish(request, "REJECTED", "ACCOUNT_UNAVAILABLE"); return;
        }
        if ("DELETE".equals(request.getRequestType())) {
            var blockers = scope.accounts().keySet().stream().sorted().flatMap(accountId -> contributors.stream()
                .flatMap(domain -> domain.deletionBlockers(accountId).stream())).distinct().sorted().toList();
            if (!blockers.isEmpty()) {
                if (blockers.stream().anyMatch(code -> !code.matches("[A-Z0-9_.:-]{1,80}"))) {
                    throw new IllegalStateException("Privacy blocker must be a non-sensitive reason code");
                }
                finish(request, "BLOCKED", String.join(",", blockers).substring(0, Math.min(1800, String.join(",", blockers).length())));
                return;
            }
        }
        if ("EXPORT".equals(request.getRequestType())) {
            var data = new LinkedHashMap<String, Object>();
            for (var contributor : contributors) data.put(contributor.domain(), contributor.exportData(request.getConsumerId()));
            if (!scope.lineage().isEmpty()) {
                var historical = new LinkedHashMap<String, Object>();
                for (var accountId : scope.accounts().keySet().stream().sorted().toList()) if (!accountId.equals(request.getConsumerId())) {
                    var domains = new LinkedHashMap<String, Object>();
                    for (var contributor : contributors) domains.put(contributor.domain(), contributor.exportData(accountId));
                    historical.put(accountId.toString(), domains);
                }
                data.put("mergedAccounts", historical);
            }
            String exported = serialize(Map.of("schemaVersion", scope.lineage().isEmpty() ? "1" : "2", "generatedAt", ConsumerPrivacyService.now().toString() + "Z", "data", data));
            if (exported.getBytes(StandardCharsets.UTF_8).length > 8 * 1024 * 1024) {
                throw new IllegalStateException("Consumer export exceeds bounded artifact size");
            }
            request.setResultHash(cipher.fingerprint("privacy-evidence", request.getId().toString(), exported));
            request.setResultCipher(cipher.encrypt("privacy-export:" + id, exported));
            request.setResultExpires(ConsumerPrivacyService.now().plusHours(properties.getPrivacyExportHours()));
            access.append(IdWorker.getId(), request.getConsumerId(), request.getTenantId(), "WORKER", id,
                "CONSUMER_DATA", request.getConsumerId(), "GENERATE_OWN_EXPORT", "privacy-worker-" + id);
            finish(request, "COMPLETED", "EXPORT_READY");
        } else {
            var counts = new LinkedHashMap<String, Object>();
            scopes.prepareErasure(scope);
            for (var accountId : scope.accounts().keySet().stream().sorted().toList()) {
                var erased = new LinkedHashMap<String, Object>();
                for (var contributor : contributors) erased.put(contributor.domain(), contributor.erase(accountId));
                if (mapper.anonymize(accountId) != 1) throw new IllegalStateException("Consumer erasure lost account lock");
                counts.put(accountId.toString(), erased);
            }
            request.setReasonCipher("");
            request.setResultCipher(null);
            // Deletion must not depend on reconstructing or exporting the personal data being erased.
            String evidence = serialize(counts);
            request.setResultHash(cipher.fingerprint("privacy-erasure", request.getId().toString(), evidence));
            finish(request, "COMPLETED", evidence);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void recordFailure(Long id) {
        var request = mapper.lock(id);
        if (request == null || !"QUEUED".equals(request.getStatus())) return;
        int attempts = request.getAttempts() + 1;
        request.setAttempts(attempts);
        request.setStatus(attempts >= 5 ? "FAILED" : "QUEUED");
        request.setOutcome("PROCESSING_RETRY_REQUIRED");
        request.setNextAttempt(ConsumerPrivacyService.now().plusSeconds(Math.min(900, 30L << Math.min(attempts - 1, 5))));
        persist(request);
        mapper.action(IdWorker.getId(), id, "WORKER", id, "FAILED_ATTEMPT", "PROCESSING_FAILURE",
            "worker-failure-" + id + "-" + request.getVersion(), cipher.fingerprint("privacy-failure", id.toString(), request.getVersion().toString()));
    }

    @Transactional(rollbackFor = Exception.class)
    public void expire() { mapper.expireExports(); mapper.expireReceipts(); }

    private void finish(ConsumerPrivacyRequest request, String status, String outcome) {
        request.setStatus(status);
        request.setOutcome(outcome);
        if ("COMPLETED".equals(status) || "REJECTED".equals(status)) request.setCompletedTime(ConsumerPrivacyService.now());
        persist(request);
        mapper.action(IdWorker.getId(), request.getId(), "WORKER", request.getId(), status, status,
            "worker-result-" + request.getId() + "-" + request.getVersion(),
            cipher.fingerprint("privacy-result", request.getId().toString(), status, outcome));
    }
    private void persist(ConsumerPrivacyRequest request) {
        if (mapper.update(request) != 1) throw new IllegalStateException("Consumer privacy request version conflict");
    }
    private String serialize(Object data) {
        try { return json.writeValueAsString(data); }
        catch (JsonProcessingException failure) { throw new IllegalStateException("Consumer privacy artifact serialization failed"); }
    }
}
