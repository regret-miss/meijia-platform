package org.ruoyi.nail.consumer.security;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.context.SaTokenContext;
import cn.dev33.satoken.context.SaTokenContextForThreadLocal;
import cn.dev33.satoken.context.model.SaRequest;
import cn.dev33.satoken.context.model.SaResponse;
import cn.dev33.satoken.context.model.SaStorage;
import cn.dev33.satoken.dao.SaTokenDao;
import cn.dev33.satoken.dao.SaTokenDaoDefaultImpl;
import cn.dev33.satoken.stp.StpLogic;
import cn.dev33.satoken.stp.StpUtil;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.ruoyi.nail.consumer.config.ConsumerProperties;
import org.ruoyi.nail.consumer.domain.ConsumerAccount;
import org.ruoyi.nail.consumer.mapper.ConsumerIdentityMapper;
import org.ruoyi.nail.consumer.service.ConsumerIdentityService;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import java.time.Duration;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

@Tag("dev")
@ResourceLock("SaManager")
class ConsumerSessionsTest {
    private SaTokenContext previousContext;
    private SaTokenDao previousDao;
    private SaTokenDaoDefaultImpl testDao;
    private StpLogic previousConsumerLogic;
    private final SaTokenContextForThreadLocal context = new SaTokenContextForThreadLocal();
    private ConsumerSessions sessions;
    private ConsumerIdentityService identities;
    private ConsumerIdentityMapper mapper;
    private ConsumerAccount account;
    private final Map<String, String> permits = new HashMap<>();

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        previousContext = SaManager.getSaTokenContext();
        previousDao = SaManager.getSaTokenDao();
        previousConsumerLogic = SaManager.stpLogicMap.get("nail-consumer");
        testDao = new SaTokenDaoDefaultImpl();
        SaManager.setSaTokenContext(context);
        SaManager.setSaTokenDao(testDao);
        var properties = new ConsumerProperties();
        var sites = mock(ConsumerSiteResolver.class);
        when(sites.require(anyString())).thenAnswer(call -> {
            var site = new ConsumerProperties.Site();
            site.setTenantId("mini".equals(call.getArgument(0)) ? "tenant-b" : "tenant-a");
            return site;
        });
        identities = mock(ConsumerIdentityService.class);
        account = new ConsumerAccount(); account.setId(7L); account.setStatus("ACTIVE");
        when(identities.requireActive(7L)).thenAnswer(ignored -> {
            if (!"ACTIVE".equals(account.getStatus())) throw new NailBusinessException(org.ruoyi.nail.shared.exception.NailErrorCode.CONSUMER_NOT_FOUND);
            return account;
        });
        mapper = mock(ConsumerIdentityMapper.class);
        when(mapper.hasMembership(eq(7L), anyString())).thenReturn(1);
        var redis = mock(RedissonClient.class);
        when(redis.getBucket(anyString(), any())).thenAnswer(call -> {
            String key = call.getArgument(0);
            RBucket<String> bucket = mock(RBucket.class);
            when(bucket.get()).thenAnswer(ignored -> permits.get(key));
            doAnswer(set -> { permits.put(key, set.getArgument(0)); return null; }).when(bucket).set(anyString(), any(Duration.class));
            when(bucket.delete()).thenAnswer(ignored -> permits.remove(key) != null);
            return bucket;
        });
        byte[] index = new byte[32]; Arrays.fill(index, (byte) 6);
        sessions = new ConsumerSessions(properties, sites, identities, mapper, redis,
            new ConsumerDataCipher(Base64.getEncoder().encodeToString(new byte[32]), Base64.getEncoder().encodeToString(index)));
        request(Map.of());
    }

    @AfterEach void restore() {
        context.clearContext();
        SaManager.setSaTokenContext(previousContext);
        SaManager.setSaTokenDao(previousDao);
        SaManager.removeStpLogic("nail-consumer");
        if (previousConsumerLogic != null) SaManager.putStpLogic(previousConsumerLogic);
        testDao.destroy();
    }

    @Test void twoSitesGetDifferentTokensAndRetainTheirOwnTenant() {
        StpLogic admin = StpUtil.stpLogic;
        var h5 = sessions.login(7L, "h5", 0);
        request(Map.of());
        var mini = sessions.login(7L, "mini", 0);
        assertNotEquals(h5.token(), mini.token());
        request(Map.of(ConsumerSessions.TOKEN_HEADER, h5.token()));
        assertEquals("tenant-a", sessions.current().tenantId());
        request(Map.of(ConsumerSessions.TOKEN_HEADER, mini.token()));
        assertEquals("tenant-b", sessions.current().tenantId());
        assertSame(admin, StpUtil.stpLogic);
    }

    @Test void revokingRedisPermitRejectsEvenAnOtherwiseValidSaToken() {
        var token = sessions.login(7L, "h5", 0);
        request(Map.of(ConsumerSessions.TOKEN_HEADER, token.token()));
        assertEquals(7L, sessions.current().consumerId());
        permits.clear();
        request(Map.of(ConsumerSessions.TOKEN_HEADER, token.token()));
        assertThrows(NailBusinessException.class, sessions::current);
    }

    @Test void logoutAndRefreshInvalidateOldTokens() {
        var old = sessions.login(7L, "h5", 0);
        request(Map.of(ConsumerSessions.TOKEN_HEADER, old.token()));
        var refreshed = sessions.refresh();
        assertNotEquals(old.token(), refreshed.token());
        request(Map.of(ConsumerSessions.TOKEN_HEADER, old.token()));
        assertThrows(RuntimeException.class, sessions::current);
        request(Map.of(ConsumerSessions.TOKEN_HEADER, refreshed.token()));
        assertEquals(7L, sessions.current().consumerId());
        sessions.logout();
        request(Map.of(ConsumerSessions.TOKEN_HEADER, refreshed.token()));
        assertThrows(RuntimeException.class, sessions::current);
    }

    @Test void tokensInOtherHeadersAreNotAccepted() {
        var token = sessions.login(7L, "h5", 0);
        request(Map.of("Authorization", "Bearer " + token.token(), "satoken", token.token()));
        assertThrows(RuntimeException.class, sessions::current);
    }

    @Test void restoringAnAccountNeverRevivesAnyPreviouslyIssuedSiteToken() {
        var h5 = sessions.login(7L, "h5", 0);
        request(Map.of());
        var mini = sessions.login(7L, "mini", 0);
        account.setStatus("MERGED"); account.setSessionEpoch(1);
        request(Map.of(ConsumerSessions.TOKEN_HEADER, h5.token()));
        assertThrows(NailBusinessException.class, sessions::current);
        account.setStatus("ACTIVE"); account.setSessionEpoch(2);
        for (String token : List.of(h5.token(), mini.token())) {
            request(Map.of(ConsumerSessions.TOKEN_HEADER, token));
            assertThrows(NailBusinessException.class, sessions::current);
            assertThrows(NailBusinessException.class, sessions::refresh);
        }
        request(Map.of());
        var fresh = sessions.login(7L, "h5", 2);
        request(Map.of(ConsumerSessions.TOKEN_HEADER, fresh.token()));
        assertEquals(2, sessions.current().sessionEpoch());
    }

    @Test void proofVerifiedBeforeRevocationCannotMintANewGenerationToken() {
        account.setSessionEpoch(2);
        assertThrows(NailBusinessException.class, () -> sessions.login(7L, "h5", 0));
        assertTrue(permits.isEmpty());
    }

    @Test void refreshCannotJumpToANewerGenerationAfterItsInitialCheck() {
        var old = sessions.login(7L, "h5", 0);
        request(Map.of(ConsumerSessions.TOKEN_HEADER, old.token()));
        var checked = new ConsumerAccount(); checked.setId(7L); checked.setStatus("ACTIVE");
        var revoked = new ConsumerAccount(); revoked.setId(7L); revoked.setStatus("ACTIVE"); revoked.setSessionEpoch(2);
        when(identities.requireActive(7L)).thenReturn(checked, revoked);
        assertThrows(NailBusinessException.class, sessions::refresh);
        assertTrue(permits.isEmpty());
    }

    @Test void malformedAndLegacyPermitsRequireFreshLogin() {
        var token = sessions.login(7L, "h5", 0);
        for (String invalid : List.of("7:h5", "7:h5:x", "7:h5:-1", "7:h5:9223372036854775808", "7:h5:0:extra")) {
            permits.replaceAll((key, value) -> invalid);
            request(Map.of(ConsumerSessions.TOKEN_HEADER, token.token()));
            assertThrows(NailBusinessException.class, sessions::current);
        }
    }

    @Test void missingTenantMembershipCannotReceiveAPermit() {
        when(mapper.hasMembership(7L, "tenant-a")).thenReturn(0);
        assertThrows(NailBusinessException.class, () -> sessions.login(7L, "h5", 0));
        assertTrue(permits.isEmpty());
    }

    private void request(Map<String, String> headers) {
        var request = mock(SaRequest.class);
        when(request.getHeader(anyString())).thenAnswer(call -> headers.get(call.getArgument(0)));
        var storage = mock(SaStorage.class);
        Map<String, Object> values = new HashMap<>();
        when(storage.get(anyString())).thenAnswer(call -> values.get(call.getArgument(0)));
        when(storage.set(anyString(), any())).thenAnswer(call -> { values.put(call.getArgument(0), call.getArgument(1)); return storage; });
        when(storage.delete(anyString())).thenAnswer(call -> { values.remove(call.getArgument(0)); return storage; });
        context.setContext(request, mock(SaResponse.class), storage);
    }
}
