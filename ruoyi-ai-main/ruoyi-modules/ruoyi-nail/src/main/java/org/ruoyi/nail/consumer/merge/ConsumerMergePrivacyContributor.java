package org.ruoyi.nail.consumer.merge;

import org.ruoyi.nail.consumer.mapper.ConsumerMergeMapper;
import org.ruoyi.nail.consumer.mapper.ConsumerMergeAddressMapper;
import org.ruoyi.nail.consumer.mapper.ConsumerMergeIdentityMapper;
import org.ruoyi.nail.consumer.mapper.ConsumerMergePrivacyMapper;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.consumer.privacy.ConsumerDataContributor;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

/** Merge evidence follows the same export/erasure transaction as the account it protects. */
@RequiredArgsConstructor
public class ConsumerMergePrivacyContributor implements ConsumerDataContributor {
    private final ConsumerMergeMapper mapper;
    private final ConsumerMergeAddressMapper addresses;
    private final ConsumerMergeIdentityMapper identities;
    private final ConsumerMergePrivacyMapper lifecycle;
    private final Clock clock;
    @Override public String domain() { return "consumer-merge"; }

    @Override public Object exportData(Long owner) {
        return mapper.exportRequests(owner).stream().map(row -> Map.of(
            "requestId", row.getId().toString(), "status", row.getStatus(),
            "keepsThisAccount", owner.equals(row.getTargetConsumerId()), "createdAt", row.getCreateTime().toString() + "Z",
            "expiresAt", row.getExpiresAt().toString() + "Z")).toList();
    }

    @Override public List<String> deletionBlockers(Long owner) {
        // Current locking read prevents a stale repeatable-read snapshot from missing a just-committed merge request.
        if (mapper.pendingForOwner(owner, LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC)) != null) return List.of("IDENTITY_MERGE_PENDING");
        return lifecycle.appliedBatches(owner).stream().allMatch(id -> lifecycle.completeExecution(id) == 1)
            ? List.of() : List.of("IDENTITY_MERGE_TRANSFER_REVIEW");
    }

    @Override public Map<String, Integer> erase(Long owner) {
        return Map.of("proofIdentitySnapshots", mapper.eraseProofIdentities(owner), "proofTokenArtifacts", mapper.eraseTokens(owner),
            "addressTransferEvidence", addresses.eraseClosedEvidence(owner),
            "identityTransferEvidence", identities.eraseClosedIdentities(owner),
            "membershipTransferEvidence", identities.eraseClosedMemberships(owner));
    }
}
