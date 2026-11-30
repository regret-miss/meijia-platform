package org.ruoyi.nail.consumer.security;

import cn.dev33.satoken.config.SaTokenConfig;
import cn.dev33.satoken.stp.StpLogic;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.ruoyi.nail.consumer.config.ConsumerProperties;
import org.ruoyi.nail.consumer.mapper.ConsumerIdentityMapper;
import org.ruoyi.nail.consumer.service.ConsumerIdentityService;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;

import java.time.Duration;

/** Kept inside a facade, not exposed as a StpLogic bean that could replace admin authentication. */
public class ConsumerSessions {
    public static final String TOKEN_HEADER = "X-Nail-Token";
    private final StpLogic logic;
    private final ConsumerProperties properties;
    private final ConsumerSiteResolver sites;
    private final ConsumerIdentityService identities;
    private final ConsumerIdentityMapper mapper;
    private final RedissonClient redis;
    private final ConsumerDataCipher cipher;

    public ConsumerSessions(ConsumerProperties properties, ConsumerSiteResolver sites,
                            ConsumerIdentityService identities, ConsumerIdentityMapper mapper,
                            RedissonClient redis, ConsumerDataCipher cipher) {
        this.properties = properties;
        this.sites = sites;
        this.identities = identities;
        this.mapper = mapper;
        this.redis = redis;
        this.cipher = cipher;
        this.logic = new StpLogic("nail-consumer");
        SaTokenConfig config = new SaTokenConfig();
        config.setTokenName(TOKEN_HEADER);
        config.setTokenStyle("random-64");
        config.setTimeout(properties.getSessionSeconds());
        config.setIsReadBody(false);
        config.setIsReadCookie(false);
        config.setIsShare(false);
        config.setIsConcurrent(true);
        logic.setConfig(config);
    }

    public SessionToken login(Long consumerId, String siteKey, long verifiedEpoch) {
        var site = sites.require(siteKey);
        var account = identities.requireActive(consumerId);
        requireEpoch(account.getSessionEpoch(), verifiedEpoch);
        if (mapper.hasMembership(consumerId, site.getTenantId()) != 1) {
            throw new NailBusinessException(NailErrorCode.CONSUMER_SITE_INVALID);
        }
        logic.login(consumerId);
        String token = logic.getTokenValue();
        try {
            // Direct Redis allow-list avoids the shared SaToken DAO's 5-second local-cache revocation delay.
            permit(token).set(consumerId + ":" + siteKey + ":" + verifiedEpoch, Duration.ofSeconds(properties.getSessionSeconds()));
        } catch (RuntimeException failure) {
            logic.logout();
            throw failure;
        }
        return new SessionToken(consumerId.toString(), TOKEN_HEADER, token, properties.getSessionSeconds());
    }

    public ConsumerPrincipal current() {
        logic.checkLogin();
        String value = permit(logic.getTokenValue()).get();
        if (value == null) throw new NailBusinessException(NailErrorCode.CONSUMER_VERIFICATION_FAILED);
        String[] parts = value.split(":", -1);
        Long consumerId = logic.getLoginIdAsLong();
        if (parts.length != 3 || !consumerId.toString().equals(parts[0])) {
            throw new NailBusinessException(NailErrorCode.CONSUMER_VERIFICATION_FAILED);
        }
        var site = sites.require(parts[1]);
        long epoch;
        try { epoch = Long.parseLong(parts[2]); }
        catch (NumberFormatException invalid) { throw new NailBusinessException(NailErrorCode.CONSUMER_VERIFICATION_FAILED); }
        requireEpoch(identities.requireActive(consumerId).getSessionEpoch(), epoch);
        if (mapper.hasMembership(consumerId, site.getTenantId()) != 1) {
            throw new NailBusinessException(NailErrorCode.CONSUMER_SITE_INVALID);
        }
        return new ConsumerPrincipal(consumerId, site.getTenantId(), parts[1], epoch);
    }

    public SessionToken refresh() {
        ConsumerPrincipal principal = current();
        // Rotate rather than accepting an expired token or extending a revoked token.
        logout();
        return login(principal.consumerId(), principal.siteKey(), principal.sessionEpoch());
    }

    public void logout() {
        String token = logic.getTokenValue();
        if (token != null) permit(token).delete();
        logic.logout();
    }

    private RBucket<String> permit(String token) {
        return redis.getBucket("nail:consumer:session:" + cipher.fingerprint("session", token), StringCodec.INSTANCE);
    }

    private static void requireEpoch(long current, long verified) {
        if (verified < 0 || current != verified) throw new NailBusinessException(NailErrorCode.CONSUMER_VERIFICATION_FAILED);
    }

    public record SessionToken(String consumerId, String tokenName, String token, long expiresIn) {
        @Override public String toString() { return "SessionToken[consumerId=" + consumerId + "]"; }
    }
}
