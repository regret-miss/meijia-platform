package org.ruoyi.nail.consumer.privacy;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.consumer.mapper.ConsumerAddressMapper;
import org.ruoyi.nail.consumer.mapper.ConsumerIdentityMapper;
import org.ruoyi.nail.consumer.mapper.ConsumerPrivacyMapper;
import org.ruoyi.nail.consumer.service.ConsumerAddressService;
import org.ruoyi.nail.consumer.security.ConsumerDataCipher;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RequiredArgsConstructor
public class ConsumerAccountDataContributor implements ConsumerDataContributor {
    private final ConsumerIdentityMapper identities;
    private final ConsumerPrivacyMapper privacy;
    private final ConsumerAddressMapper addresses;
    private final ConsumerAddressService addressService;
    private final ConsumerDataCipher cipher;

    @Override public String domain() { return "consumer"; }

    @Override public Object exportData(Long owner) {
        var account = identities.findConsumer(owner);
        var phones = identities.listForConsumer(owner).stream().filter(identity -> "PHONE".equals(identity.getIdentityType()))
            .map(identity -> cipher.decrypt("identity:" + identity.getExternalHash(), identity.getExternalCipher())).toList();
        return Map.of("profile", Map.of("consumerId", owner.toString(), "displayName", account.getDisplayName(), "verifiedPhones", phones),
            "identities", privacy.identitySummary(owner), "memberships", privacy.memberships(owner),
            "addresses", addressService.export(owner), "consents", privacy.consents(owner));
    }

    @Override public List<String> deletionBlockers(Long consumerId) { return List.of(); }

    @Override public Map<String, Integer> erase(Long owner) {
        var counts = new LinkedHashMap<String, Integer>();
        counts.put("addresses", addresses.erase(owner));
        counts.put("identities", privacy.eraseIdentities(owner));
        counts.put("memberships", privacy.eraseMemberships(owner));
        counts.put("requestReasons", privacy.redactReasons(owner));
        counts.put("consentNetworkFields", privacy.redactConsentNetwork(owner));
        counts.put("loginNetworkFields", privacy.redactLoginNetwork(owner));
        counts.put("exportArtifacts", privacy.eraseExports(owner));
        // Account status is changed by the coordinator after every data domain has succeeded.
        return counts;
    }
}
