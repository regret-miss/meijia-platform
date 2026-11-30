package org.ruoyi.nail.consumer.service;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.consumer.domain.ConsumerMutation;
import org.ruoyi.nail.consumer.mapper.ConsumerIdentityMapper;
import org.ruoyi.nail.consumer.mapper.ConsumerMutationMapper;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.request.NailRequestIds;
import org.springframework.transaction.annotation.Transactional;
import java.util.function.Supplier;

/** Serializes writes for an owner and commits a non-sensitive receipt with the domain changes. */
@RequiredArgsConstructor
public class ConsumerMutationService {
    private final ConsumerIdentityMapper identities;
    private final ConsumerMutationMapper mapper;

    @Transactional(rollbackFor = Exception.class)
    public Receipt execute(ConsumerPrincipal principal, String operation, String requestId, String hash, Supplier<Receipt> action) {
        NailRequestIds.requireValid(requestId);
        Long owner = principal.consumerId();
        var account = identities.lockConsumer(owner);
        principal.requireAccount(account);
        var existing = mapper.find(owner, requestId);
        if (existing != null) {
            if (!operation.equals(existing.getOperation()) || !hash.equals(existing.getRequestHash())) {
                throw new NailBusinessException(NailErrorCode.REQUEST_ID_CONFLICT);
            }
            return new Receipt(existing.getResourceId(), existing.getResultVersion());
        }
        Receipt result = action.get();
        ConsumerMutation mutation = new ConsumerMutation();
        mutation.setConsumerId(owner);
        mutation.setRequestId(requestId);
        mutation.setOperation(operation);
        mutation.setRequestHash(hash);
        mutation.setResourceId(result.resourceId());
        mutation.setResultVersion(result.version());
        mapper.insert(mutation);
        identities.recordActivity(owner);
        return result;
    }

    public record Receipt(String resourceId, int version) { }
}
