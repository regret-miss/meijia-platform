package org.ruoyi.nail.consumer.merge;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.consumer.domain.ConsumerAddress;
import org.ruoyi.nail.consumer.mapper.ConsumerIdentityMapper;
import org.ruoyi.nail.consumer.mapper.ConsumerMergeAddressMapper;
import org.ruoyi.nail.consumer.mapper.ConsumerMergeMapper;
import org.ruoyi.nail.consumer.security.ConsumerDataCipher;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Address participant for the merge coordinator; never call as a standalone consumer mutation. */
@RequiredArgsConstructor
public class ConsumerMergeAddressTransfer {
    private final ConsumerMergeAddressMapper mapper;
    private final ConsumerIdentityMapper identities;
    private final ConsumerMergeMapper requests;
    private final ConsumerDataCipher cipher;

    /** The caller owns identity locks and must commit account state, other domains and audit in this transaction. */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public int transfer(Long requestId) {
        var request = lockScope(requestId);
        var existing = mapper.lockBatch(requestId);
        if (existing != null) {
            if (!"APPLIED".equals(existing.status())) conflict();
            validateApplied(existing);
            return existing.movedCount();
        }
        if (!"PENDING_REVIEW".equals(request.getStatus())) conflict();
        var target = mapper.lockAddresses(request.getTargetConsumerId());
        var source = mapper.lockAddresses(request.getSourceConsumerId());
        if (target.size() + source.size() > 20) throw new NailBusinessException(NailErrorCode.CONSUMER_ADDRESS_LIMIT);
        validateDefaults(target); validateDefaults(source);
        mapper.insertBatch(new ConsumerMergeAddressMapper.Batch(requestId, request.getTargetConsumerId(), request.getSourceConsumerId(), "APPLIED", source.size()));
        for (var address : target) journal(requestId, address, address.getConsumerId(), address.getIsDefault());
        for (var address : source) {
            Long originalOwner = address.getConsumerId(); boolean originalDefault = address.getIsDefault();
            move(address, request.getTargetConsumerId(), target.isEmpty() && originalDefault);
            journal(requestId, address, originalOwner, originalDefault);
        }
        return source.size();
    }

    /** Refuse any intervening address addition, edit, deletion, default change or owner change. */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public int rollback(Long requestId) {
        lockScope(requestId);
        var batch = mapper.lockBatch(requestId);
        if (batch == null) conflict();
        if ("ROLLED_BACK".equals(batch.status())) return batch.movedCount();
        if (!"APPLIED".equals(batch.status())) conflict();
        var addresses = validateApplied(batch);
        var items = mapper.items(requestId);
        // Verify and decrypt every source item before writing. Any failure rolls the entire caller transaction back.
        Map<Long, String> encoded = new HashMap<>();
        for (var item : items) if (item.originalOwner().equals(batch.sourceConsumerId())) {
            var address = addresses.get(item.addressId());
            encoded.put(item.addressId(), cipher.encrypt(purpose(batch.sourceConsumerId(), address.getId()),
                cipher.decrypt(purpose(address.getConsumerId(), address.getId()), address.getPayloadCipher())));
        }
        for (var item : items) if (item.originalOwner().equals(batch.sourceConsumerId())) {
            var address = addresses.get(item.addressId());
            if (mapper.move(address.getId(), batch.targetConsumerId(), address.getVersion(), batch.sourceConsumerId(),
                encoded.get(item.addressId()), item.originalDefault()) != 1) conflict();
        }
        if (mapper.finishRollback(requestId) != 1) conflict();
        return batch.movedCount();
    }

    private ConsumerMergeRequest lockScope(Long id) {
        var snapshot = requests.request(id);
        if (snapshot == null) throw new NailBusinessException(NailErrorCode.CONSUMER_MERGE_NOT_FOUND);
        Stream.of(snapshot.getTargetConsumerId(), snapshot.getSourceConsumerId()).sorted().forEach(owner -> {
            var account = identities.lockConsumer(owner);
            if (account == null || "DELETED".equals(account.getStatus())) conflict();
        });
        return requests.lockRequest(id);
    }

    private Map<Long, ConsumerAddress> validateApplied(ConsumerMergeAddressMapper.Batch batch) {
        var target = mapper.lockAddresses(batch.targetConsumerId());
        if (!mapper.lockAddresses(batch.sourceConsumerId()).isEmpty()) conflict();
        var items = mapper.items(batch.requestId());
        if (target.size() != items.size()) conflict();
        Map<Long, ConsumerAddress> byId = target.stream().collect(Collectors.toMap(ConsumerAddress::getId, row -> row));
        int moved = 0;
        for (var item : items) {
            if (!item.originalOwner().equals(batch.sourceConsumerId()) && !item.originalOwner().equals(batch.targetConsumerId())) conflict();
            var address = byId.get(item.addressId());
            if (address == null || address.getVersion() != item.appliedVersion() || !hash(address).equals(item.appliedHash())) conflict();
            if (item.originalOwner().equals(batch.sourceConsumerId())) moved++;
        }
        if (moved != batch.movedCount()) conflict();
        return byId;
    }

    private void move(ConsumerAddress address, Long nextOwner, boolean isDefault) {
        String payload = cipher.encrypt(purpose(nextOwner, address.getId()),
            cipher.decrypt(purpose(address.getConsumerId(), address.getId()), address.getPayloadCipher()));
        if (mapper.move(address.getId(), address.getConsumerId(), address.getVersion(), nextOwner, payload, isDefault) != 1) conflict();
        address.setConsumerId(nextOwner); address.setPayloadCipher(payload); address.setIsDefault(isDefault); address.setVersion(address.getVersion() + 1);
    }
    private void journal(Long request, ConsumerAddress address, Long owner, boolean wasDefault) {
        mapper.insertItem(new ConsumerMergeAddressMapper.Item(request, address.getId(), owner, wasDefault, address.getVersion(), hash(address)));
    }
    private String hash(ConsumerAddress address) {
        return cipher.fingerprint("merge-address-v1", address.getId().toString(), address.getConsumerId().toString(),
            address.getTenantId(), address.getPayloadCipher(), address.getIsDefault().toString(), address.getVersion().toString());
    }
    private static void validateDefaults(List<ConsumerAddress> rows) {
        if (!rows.isEmpty() && rows.stream().filter(ConsumerAddress::getIsDefault).count() != 1) conflict();
    }
    private static String purpose(Long owner, Long address) { return "address:" + owner + ":" + address; }
    private static void conflict() { throw new NailBusinessException(NailErrorCode.CONSUMER_MERGE_TRANSFER_CONFLICT); }
}
