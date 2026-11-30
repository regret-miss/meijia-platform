package org.ruoyi.nail.consumer.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.consumer.domain.ConsumerAddress;
import org.ruoyi.nail.consumer.dto.AddressDetails;
import org.ruoyi.nail.consumer.mapper.ConsumerAccessMapper;
import org.ruoyi.nail.consumer.mapper.ConsumerAddressMapper;
import org.ruoyi.nail.consumer.security.ConsumerDataCipher;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

@RequiredArgsConstructor
public class ConsumerAddressService {
    private final ConsumerAddressMapper mapper;
    private final ConsumerAccessMapper access;
    private final ConsumerMutationService mutations;
    private final ConsumerDataCipher cipher;
    private final ObjectMapper json;

    public List<MaskedAddress> list(Long owner) {
        return mapper.list(owner).stream().map(address -> {
            AddressDetails data = decode(address);
            String first = data.recipient().substring(0, data.recipient().offsetByCodePoints(0, 1));
            return new MaskedAddress(address.getId().toString(), first + "**", data.phone().substring(0, 3) + "****" + data.phone().substring(7),
                data.province() + data.city() + data.district(), address.getIsDefault(), address.getVersion());
        }).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public AddressView detail(ConsumerPrincipal principal, Long id, String requestId) {
        ConsumerAddress address = require(principal.consumerId(), id);
        access.append(IdWorker.getId(), principal.consumerId(), principal.tenantId(), "CONSUMER", principal.consumerId(),
            "ADDRESS", id, "EDIT_ADDRESS", requestId);
        return new AddressView(id.toString(), decode(address), address.getIsDefault(), address.getVersion());
    }

    public ConsumerMutationService.Receipt create(ConsumerPrincipal principal, AddressDetails details, boolean isDefault, String requestId) {
        String serialized = encode(details);
        return mutations.execute(principal, "ADDRESS_CREATE", requestId,
            cipher.fingerprint("address-create", serialized, Boolean.toString(isDefault)), () -> {
                int count = mapper.count(principal.consumerId());
                if (count >= 20) throw new NailBusinessException(NailErrorCode.CONSUMER_ADDRESS_LIMIT);
                ConsumerAddress address = new ConsumerAddress();
                address.setId(IdWorker.getId());
                address.setConsumerId(principal.consumerId());
                address.setTenantId(principal.tenantId());
                address.setIsDefault(isDefault || count == 0);
                address.setVersion(0);
                address.setPayloadCipher(cipher.encrypt(purpose(address), serialized));
                if (address.getIsDefault()) mapper.clearDefault(principal.consumerId(), address.getId());
                mapper.insert(address);
                return new ConsumerMutationService.Receipt(address.getId().toString(), 0);
            });
    }

    public ConsumerMutationService.Receipt update(ConsumerPrincipal principal, Long id, AddressDetails details,
                                                   boolean isDefault, int version, String requestId) {
        String serialized = encode(details);
        return mutations.execute(principal, "ADDRESS_UPDATE", requestId,
            cipher.fingerprint("address-update", id.toString(), serialized, Boolean.toString(isDefault), Integer.toString(version)), () -> {
                ConsumerAddress address = require(principal.consumerId(), id);
                if (address.getVersion() != version) throw new NailBusinessException(NailErrorCode.CONSUMER_VERSION_CONFLICT);
                // A current default remains the default until another address explicitly replaces it.
                address.setIsDefault(isDefault || address.getIsDefault());
                address.setPayloadCipher(cipher.encrypt(purpose(address), serialized));
                if (address.getIsDefault()) mapper.clearDefault(principal.consumerId(), id);
                if (mapper.update(address) != 1) throw new NailBusinessException(NailErrorCode.CONSUMER_VERSION_CONFLICT);
                return new ConsumerMutationService.Receipt(id.toString(), version + 1);
            });
    }

    public ConsumerMutationService.Receipt delete(ConsumerPrincipal principal, Long id, int version, String requestId) {
        return mutations.execute(principal, "ADDRESS_DELETE", requestId,
            cipher.fingerprint("address-delete", id.toString(), Integer.toString(version)), () -> {
                ConsumerAddress address = require(principal.consumerId(), id);
                if (mapper.delete(principal.consumerId(), id, version) != 1) throw new NailBusinessException(NailErrorCode.CONSUMER_VERSION_CONFLICT);
                if (address.getIsDefault()) {
                    var remaining = mapper.list(principal.consumerId());
                    if (!remaining.isEmpty()) mapper.promoteDefault(principal.consumerId(), remaining.get(0).getId());
                }
                return new ConsumerMutationService.Receipt(id.toString(), version + 1);
            });
    }

    /** Called by the privacy contributor inside the request's audited transaction. */
    public List<AddressView> export(Long owner) {
        return mapper.list(owner).stream().map(address -> new AddressView(address.getId().toString(), decode(address),
            address.getIsDefault(), address.getVersion())).toList();
    }

    private ConsumerAddress require(Long owner, Long id) {
        ConsumerAddress address = mapper.find(owner, id);
        if (address == null) throw new NailBusinessException(NailErrorCode.CONSUMER_ADDRESS_NOT_FOUND);
        return address;
    }
    private String encode(AddressDetails details) {
        try { return json.writeValueAsString(details); }
        catch (JsonProcessingException failure) { throw new IllegalStateException("Address serialization failed"); }
    }
    private AddressDetails decode(ConsumerAddress address) {
        try { return json.readValue(cipher.decrypt(purpose(address), address.getPayloadCipher()), AddressDetails.class); }
        catch (JsonProcessingException failure) { throw new IllegalStateException("Address decoding failed"); }
    }
    private static String purpose(ConsumerAddress address) { return "address:" + address.getConsumerId() + ":" + address.getId(); }
    public record MaskedAddress(String id, String recipient, String phone, String region, boolean isDefault, int version) { }
    public record AddressView(String id, AddressDetails details, boolean isDefault, int version) {
        @Override public String toString() { return "AddressView[id=" + id + "]"; }
    }
}
