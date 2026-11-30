package org.ruoyi.nail.consumer.merge;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.consumer.domain.ConsumerAccount;
import org.ruoyi.nail.consumer.domain.ConsumerIdentity;
import org.ruoyi.nail.consumer.mapper.ConsumerIdentityMapper;
import org.ruoyi.nail.consumer.mapper.ConsumerMergeMapper;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** First participant in a merge transaction: identity locks precede account and request locks. */
@RequiredArgsConstructor
public class ConsumerMergeScopeLocks {
    public record Scope(ConsumerMergeRequest request, Map<Long, ConsumerAccount> accounts, List<ConsumerIdentity> identities) { }
    private final ConsumerIdentityMapper identities;
    private final ConsumerMergeMapper requests;

    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public Scope lock(Long requestId) {
        // A joining annotation cannot upgrade the outer isolation. Require it explicitly for the second snapshot.
        if (!Integer.valueOf(TransactionDefinition.ISOLATION_READ_COMMITTED)
            .equals(TransactionSynchronizationManager.getCurrentTransactionIsolationLevel())) {
            throw new IllegalStateException("Merge ownership transfer requires an outer READ_COMMITTED transaction");
        }
        var snapshot = requests.request(requestId);
        if (snapshot == null) throw new NailBusinessException(NailErrorCode.CONSUMER_MERGE_NOT_FOUND);
        var owners = Stream.of(snapshot.getTargetConsumerId(), snapshot.getSourceConsumerId()).sorted().toList();
        var candidates = identities.listForMerge(owners.get(0), owners.get(1));
        var locked = new ArrayList<ConsumerIdentity>();
        for (var candidate : candidates) {
            var current = identities.lockIdentity(candidate.getExternalHash());
            if (current == null || !candidate.getId().equals(current.getId()) || !owners.contains(current.getConsumerId())) conflict();
            locked.add(current);
        }
        Map<Long, ConsumerAccount> accounts = new LinkedHashMap<>();
        for (var owner : owners) {
            var account = identities.lockConsumer(owner);
            if (account == null || "DELETED".equals(account.getStatus())) conflict();
            accounts.put(owner, account);
        }
        // A login/bind may have committed a new identity between enumeration and account locks.
        // Detect it without taking a new identity lock after an account lock (which could deadlock with bind).
        Set<Long> currentIds = owners.stream().flatMap(owner -> identities.currentIdentityIds(owner).stream())
            .collect(Collectors.toSet());
        if (!currentIds.equals(locked.stream().map(ConsumerIdentity::getId).collect(Collectors.toSet()))) conflict();
        var request = requests.lockRequest(requestId);
        if (request == null || !snapshot.getTargetConsumerId().equals(request.getTargetConsumerId())
            || !snapshot.getSourceConsumerId().equals(request.getSourceConsumerId())) conflict();
        return new Scope(request, Map.copyOf(accounts), List.copyOf(locked));
    }

    private static void conflict() { throw new NailBusinessException(NailErrorCode.CONSUMER_MERGE_TRANSFER_CONFLICT); }
}
