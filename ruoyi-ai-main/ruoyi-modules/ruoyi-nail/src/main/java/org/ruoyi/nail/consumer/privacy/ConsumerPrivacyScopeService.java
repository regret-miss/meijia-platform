package org.ruoyi.nail.consumer.privacy;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.consumer.domain.ConsumerAccount;
import org.ruoyi.nail.consumer.mapper.ConsumerIdentityMapper;
import org.ruoyi.nail.consumer.mapper.ConsumerMergePrivacyMapper;
import org.ruoyi.nail.consumer.mapper.ConsumerMergePrivacyMapper.Edge;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.TransactionDefinition;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.stream.Collectors;

/** Locks the complete current and historical account scope before a privacy request row is locked. */
@RequiredArgsConstructor
public class ConsumerPrivacyScopeService {
    public record Scope(Long owner, Map<Long, ConsumerAccount> accounts, List<Edge> lineage) { }
    private final ConsumerIdentityMapper identities;
    private final ConsumerMergePrivacyMapper merges;

    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public Scope lock(Long owner) {
        if (!Integer.valueOf(TransactionDefinition.ISOLATION_READ_COMMITTED)
            .equals(TransactionSynchronizationManager.getCurrentTransactionIsolationLevel())) {
            throw new IllegalStateException("Privacy scope requires an outer READ_COMMITTED transaction");
        }
        var lineage = merges.lineage(owner);
        var owners = Stream.concat(Stream.of(owner), lineage.stream().map(Edge::sourceConsumerId)).distinct().sorted().toList();
        // Login/bind lock identities before accounts. Use the same order before erasing identities.
        var candidates = identities.listForOwners(owners);
        for (var candidate : candidates) {
            var identity = identities.lockIdentity(candidate.getExternalHash());
            if (identity == null || !identity.getId().equals(candidate.getId()) || !owners.contains(identity.getConsumerId())) inconsistent();
        }
        Map<Long, ConsumerAccount> accounts = new LinkedHashMap<>();
        for (var id : owners) {
            var account = identities.lockConsumer(id);
            if (account == null || !id.equals(owner) && !"MERGED".equals(account.getStatus())) inconsistent();
            accounts.put(id, account);
        }
        // A merge or rollback can commit during enumeration. Never use a partial or stale ownership scope.
        if (!lineage.equals(merges.lineage(owner))) inconsistent();
        var currentIds = owners.stream().flatMap(id -> identities.currentIdentityIds(id).stream()).collect(Collectors.toSet());
        if (!currentIds.equals(candidates.stream().map(row -> row.getId()).collect(Collectors.toSet()))) inconsistent();
        for (var edge : lineage) if (merges.completeExecution(edge.requestId()) != 1) inconsistent();
        return new Scope(owner, Map.copyOf(accounts), List.copyOf(lineage));
    }

    /** Closes rollback evidence only in the same transaction that erases every account in the scope. */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void prepareErasure(Scope scope) {
        for (var edge : scope.lineage()) {
            if (merges.closeExecution(edge.requestId()) != 1 || merges.closeAddresses(edge.requestId()) != 1
                || merges.closeIdentities(edge.requestId()) != 1) inconsistent();
        }
    }
    private static void inconsistent() { throw new IllegalStateException("Consumer ownership lineage changed or is incomplete; retry required"); }
}
