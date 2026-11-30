package org.ruoyi.nail.consumer.merge;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.consumer.domain.ConsumerIdentity;
import org.ruoyi.nail.consumer.mapper.ConsumerMergeIdentityMapper;
import org.ruoyi.nail.consumer.mapper.ConsumerMergeIdentityMapper.*;
import org.ruoyi.nail.consumer.security.ConsumerDataCipher;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Internal participant. The coordinator must update both account epochs/status, other domains and audit atomically. */
@RequiredArgsConstructor
public class ConsumerMergeIdentityTransfer {
    public record Receipt(int identities, int memberships) { }
    private final ConsumerMergeScopeLocks locks;
    private final ConsumerMergeIdentityMapper mapper;
    private final ConsumerDataCipher cipher;

    /** Call before participants that acquire account locks; the outer transaction must use READ_COMMITTED. */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public Receipt transfer(Long requestId) {
        var scope = locks.lock(requestId);
        var request = scope.request();
        var existing = mapper.lockBatch(requestId);
        if (existing != null) {
            if (!"APPLIED".equals(existing.status())) conflict();
            validateApplied(scope, existing);
            return receipt(existing);
        }
        if (!"PENDING_REVIEW".equals(request.getStatus()) || scope.accounts().values().stream().anyMatch(a -> !"ACTIVE".equals(a.getStatus()))) conflict();
        Long target = request.getTargetConsumerId(), source = request.getSourceConsumerId();
        var sourceIdentities = scope.identities().stream().filter(row -> source.equals(row.getConsumerId())).toList();
        if (sourceIdentities.isEmpty() || sourceIdentities.size() == scope.identities().size()) conflict();
        var targetMemberships = mapper.memberships(target);
        var sourceMemberships = mapper.memberships(source);
        var batch = new Batch(requestId, target, source, "APPLIED", sourceIdentities.size(), sourceMemberships.size());
        mapper.insertBatch(batch);
        for (var row : scope.identities()) {
            Long originalOwner = row.getConsumerId();
            if (source.equals(originalOwner)) {
                if (mapper.moveIdentity(row.getId(), source, target) != 1) conflict();
                row.setConsumerId(target);
            }
            mapper.insertItem(new Item(requestId, row.getId(), originalOwner, hash(row)));
        }
        for (var row : Stream.concat(targetMemberships.stream(), sourceMemberships.stream()).toList()) {
            mapper.insertMembershipItem(new MembershipItem(requestId, row.consumerId(), row.tenantId(), row.createTime()));
        }
        var existingTenants = targetMemberships.stream().map(Membership::tenantId).collect(Collectors.toSet());
        for (var row : sourceMemberships) {
            if (!existingTenants.contains(row.tenantId())) mapper.insertMembership(new Membership(target, row.tenantId(), row.createTime()));
            if (mapper.deleteMembership(source, row.tenantId()) != 1) conflict();
        }
        return receipt(batch);
    }

    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public Receipt rollback(Long requestId) {
        var scope = locks.lock(requestId);
        var batch = mapper.lockBatch(requestId);
        if (batch == null) conflict();
        if ("ROLLED_BACK".equals(batch.status())) return receipt(batch);
        if (!"APPLIED".equals(batch.status())) conflict();
        validateApplied(scope, batch);
        for (var item : mapper.items(requestId)) if (batch.sourceConsumerId().equals(item.originalOwner())) {
            if (mapper.moveIdentity(item.identityId(), batch.targetConsumerId(), batch.sourceConsumerId()) != 1) conflict();
        }
        var memberships = mapper.membershipItems(requestId);
        var kept = memberships.stream().filter(row -> batch.targetConsumerId().equals(row.originalOwner()))
            .map(MembershipItem::tenantId).collect(Collectors.toSet());
        for (var item : memberships) if (batch.sourceConsumerId().equals(item.originalOwner())) {
            mapper.insertMembership(new Membership(batch.sourceConsumerId(), item.tenantId(), item.originalTime()));
            if (!kept.contains(item.tenantId()) && mapper.deleteMembership(batch.targetConsumerId(), item.tenantId()) != 1) conflict();
        }
        if (mapper.finishRollback(requestId) != 1) conflict();
        return receipt(batch);
    }

    private void validateApplied(ConsumerMergeScopeLocks.Scope scope, Batch batch) {
        var items = mapper.items(batch.requestId());
        if (scope.identities().size() != items.size()) conflict();
        var byId = scope.identities().stream().collect(Collectors.toMap(ConsumerIdentity::getId, row -> row));
        int moved = 0;
        for (var item : items) {
            if (!List.of(batch.targetConsumerId(), batch.sourceConsumerId()).contains(item.originalOwner())) conflict();
            var current = byId.get(item.identityId());
            if (current == null || !batch.targetConsumerId().equals(current.getConsumerId()) || !item.appliedHash().equals(hash(current))) conflict();
            if (batch.sourceConsumerId().equals(item.originalOwner())) moved++;
        }
        if (moved != batch.identityCount() || !mapper.memberships(batch.sourceConsumerId()).isEmpty()) conflict();
        var membershipItems = mapper.membershipItems(batch.requestId());
        Map<String, LocalDateTime> expected = new LinkedHashMap<>();
        int memberships = 0;
        // Existing target timestamps win for overlapping membership; a merge does not invent a new join time.
        for (var item : membershipItems) if (batch.targetConsumerId().equals(item.originalOwner())) expected.put(item.tenantId(), item.originalTime());
        for (var item : membershipItems) {
            if (batch.sourceConsumerId().equals(item.originalOwner())) {
                expected.putIfAbsent(item.tenantId(), item.originalTime()); memberships++;
            } else if (!batch.targetConsumerId().equals(item.originalOwner())) conflict();
        }
        Map<String, LocalDateTime> actual = mapper.memberships(batch.targetConsumerId()).stream()
            .collect(Collectors.toMap(Membership::tenantId, Membership::createTime));
        if (memberships != batch.membershipCount() || !actual.equals(expected)) conflict();
    }

    private String hash(ConsumerIdentity row) {
        return cipher.fingerprint("merge-identity-v1", row.getId().toString(), row.getConsumerId().toString(), row.getIdentityType(),
            row.getAppId(), row.getExternalHash(), row.getExternalCipher());
    }
    private static Receipt receipt(Batch batch) { return new Receipt(batch.identityCount(), batch.membershipCount()); }
    private static void conflict() { throw new NailBusinessException(NailErrorCode.CONSUMER_MERGE_TRANSFER_CONFLICT); }
}
