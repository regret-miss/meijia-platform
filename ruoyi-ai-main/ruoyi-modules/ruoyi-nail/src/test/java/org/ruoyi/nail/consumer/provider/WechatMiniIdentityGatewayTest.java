package org.ruoyi.nail.consumer.provider;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.nail.consumer.config.ConsumerProperties;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import static org.junit.jupiter.api.Assertions.*;

@Tag("dev")
class WechatMiniIdentityGatewayTest {
    private final ObjectMapper json = new ObjectMapper();
    private final WechatMiniIdentityGateway gateway = new WechatMiniIdentityGateway(json);

    @Test void returnsOnlyVerifiedIdentifiersNotSessionKey() throws Exception {
        var site = new ConsumerProperties.Site(); site.setAppId("wx-app"); site.setOpenPlatformId("platform-a");
        var identities = gateway.parse(site, json.readTree("{\"openid\":\"open-1\",\"unionid\":\"union-1\",\"session_key\":\"sensitive-key\"}"));
        assertEquals(2, identities.size());
        assertEquals("wx-app", identities.get(0).appId());
        assertEquals("platform-a", identities.get(1).appId());
        assertFalse(identities.toString().contains("sensitive-key"));
        assertFalse(identities.toString().contains("open-1"));
    }

    @Test void rejectsProviderErrorAndMissingOrMalformedOpenId() throws Exception {
        var site = new ConsumerProperties.Site(); site.setAppId("wx-app");
        for (String payload : new String[]{"{\"errcode\":40029,\"openid\":\"do-not-use\"}", "{}", "{\"openid\":12}"}) {
            assertThrows(NailBusinessException.class, () -> gateway.parse(site, json.readTree(payload)));
        }
    }

    @Test void unionIdCannotMergeAccountsWithoutConfiguredOpenPlatformNamespace() throws Exception {
        var site = new ConsumerProperties.Site(); site.setAppId("wx-app");
        assertEquals(1, gateway.parse(site, json.readTree("{\"openid\":\"open-1\",\"unionid\":\"union-1\"}")).size());
    }
}
