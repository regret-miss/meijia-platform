package org.ruoyi.nail.consumer.merge;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.consumer.domain.ConsumerAccount;
import org.ruoyi.nail.consumer.mapper.ConsumerMergeAssessmentMapper;
import org.ruoyi.nail.consumer.mapper.ConsumerMergeExecutionMapper;
import org.ruoyi.nail.consumer.mapper.ConsumerMergeExecutionMapper.Execution;
import org.ruoyi.nail.consumer.mapper.ConsumerMergeMapper;
import org.ruoyi.nail.consumer.security.ConsumerDataCipher;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Atomic ownership coordinator. Domain conflicts require manual resolution before approval or rollback. */
@RequiredArgsConstructor
public class ConsumerMergeExecutionService {
    public enum RollbackReason { INCORRECT_MATCH, USER_DISPUTE }
    private final ConsumerMergeScopeLocks locks;
    private final ConsumerMergeAssessmentService assessments;
    private final ConsumerMergeIdentityTransfer identities;
    private final ConsumerMergeAddressTransfer addresses;
    private final ConsumerMergeCommands commands;
    private final ConsumerMergeMapper requests;
    private final ConsumerMergeExecutionMapper mapper;
    private final ConsumerMergeAssessmentMapper facts;
    private final ConsumerDataCipher cipher;
    private final ConsumerMergeGuards guards;

    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public Execution execute(String tenant, Long actor, Long id, int version, String digest, String requestId) {
        inTenant(tenant, id);
        if (digest == null || !digest.matches("[a-f0-9]{64}")) conflict();
        var command = new ConsumerMergeCommands.Command(ConsumerMergeCommands.Actor.STAFF, actor, tenant, requestId,
            "EXECUTE", cipher.fingerprint("merge-execute-v1", id.toString(), Integer.toString(version), digest), "DUAL_IDENTITY_CONFIRMED");
        commands.execute(command, () -> {
            var scope = locks.lock(id);
            inTenant(tenant, id);
            var assessment = assessments.assessLocked(scope);
            if (assessment.requestVersion() != version || !assessment.eligible() || !digest.equals(assessment.digest())) conflict();
            var request = scope.request();
            // Chained merges need ancestry-aware privacy and rollback; until that lifecycle exists, require manual handling.
            if (mapper.activeForPair(request.getTargetConsumerId(), request.getSourceConsumerId()) != null) conflict();
            identities.transfer(id);
            addresses.transfer(id);
            var target = scope.accounts().get(request.getTargetConsumerId());
            var source = scope.accounts().get(request.getSourceConsumerId());
            changeAccount(target, "ACTIVE");
            changeAccount(source, "MERGED");
            mapper.insert(new Execution(id, target.getId(), source.getId(), "APPLIED", target.getVersion() + 1, source.getVersion() + 1,
                target.getSessionEpoch() + 1, source.getSessionEpoch() + 1, digest));
            if (mapper.changeRequest(id, "PENDING_REVIEW", "EXECUTED", version, actor, "DUAL_IDENTITY_CONFIRMED") != 1) conflict();
            return id;
        });
        return mapper.lock(id);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public Execution rollback(String tenant, Long actor, Long id, int version, RollbackReason reason, String requestId) {
        inTenant(tenant, id);
        if (reason == null) conflict();
        var command = new ConsumerMergeCommands.Command(ConsumerMergeCommands.Actor.STAFF, actor, tenant, requestId,
            "ROLLBACK", cipher.fingerprint("merge-rollback-v1", id.toString(), Integer.toString(version), reason.name()), reason.name());
        commands.execute(command, () -> {
            var scope = locks.lock(id);
            var request = scope.request();
            var execution = mapper.lock(id);
            if (!"EXECUTED".equals(request.getStatus()) || request.getVersion() != version || execution == null || !"APPLIED".equals(execution.status())) conflict();
            var target = scope.accounts().get(request.getTargetConsumerId());
            var source = scope.accounts().get(request.getSourceConsumerId());
            requireUnchanged(target, "ACTIVE", execution.targetVersion(), execution.targetEpoch());
            requireUnchanged(source, "MERGED", execution.sourceVersion(), execution.sourceEpoch());
            if (facts.unresolvedPrivacy(target.getId()) != null || facts.unresolvedPrivacy(source.getId()) != null) conflict();
            if (!guards.blockers(target.getId(), source.getId()).isEmpty()) conflict();
            // Identity participant must run first to preserve identity -> account lock order.
            identities.rollback(id);
            addresses.rollback(id);
            changeAccount(target, "ACTIVE");
            changeAccount(source, "ACTIVE");
            if (mapper.finishRollback(id) != 1 || mapper.changeRequest(id, "EXECUTED", "ROLLED_BACK", version, actor, reason.name()) != 1) conflict();
            return id;
        });
        return mapper.lock(id);
    }

    private void changeAccount(ConsumerAccount account, String next) {
        if (mapper.changeAccount(account.getId(), account.getStatus(), next, account.getVersion(), account.getSessionEpoch()) != 1) conflict();
    }
    private static void requireUnchanged(ConsumerAccount account, String status, int version, long epoch) {
        if (account == null || !status.equals(account.getStatus()) || account.getVersion() != version || account.getSessionEpoch() != epoch) conflict();
    }
    private void inTenant(String tenant, Long id) {
        var request = requests.request(id);
        if (tenant == null || request == null || !tenant.equals(request.getTenantId())) throw new NailBusinessException(NailErrorCode.CONSUMER_MERGE_NOT_FOUND);
    }
    private static void conflict() { throw new NailBusinessException(NailErrorCode.CONSUMER_MERGE_TRANSFER_CONFLICT); }
}
