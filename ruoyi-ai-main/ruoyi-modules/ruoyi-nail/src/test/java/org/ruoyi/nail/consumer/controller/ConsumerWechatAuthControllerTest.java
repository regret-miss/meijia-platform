package org.ruoyi.nail.consumer.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.nail.consumer.config.ConsumerProperties;
import org.ruoyi.nail.consumer.domain.VerifiedIdentity;
import org.ruoyi.nail.consumer.provider.WechatMiniIdentityGateway;
import org.ruoyi.nail.consumer.security.ConsumerDataCipher;
import org.ruoyi.nail.consumer.security.ConsumerSessions;
import org.ruoyi.nail.consumer.security.ConsumerSiteResolver;
import org.ruoyi.nail.consumer.service.ConsumerAuthenticationService;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.social.mapper.ConsumerSocialMapper;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

@Tag("dev")
class ConsumerWechatAuthControllerTest {
    private final ConsumerAuthenticationService authentication = mock(ConsumerAuthenticationService.class);
    private final ConsumerSiteResolver sites = mock(ConsumerSiteResolver.class);
    private final ConsumerDataCipher cipher = mock(ConsumerDataCipher.class);
    private final ConsumerSocialMapper socialMapper = mock(ConsumerSocialMapper.class);
    private final ConsumerWechatAuthController controller =
        new ConsumerWechatAuthController(authentication, sites, cipher, socialMapper);

    private MockMvc mvc() {
        return MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new ConsumerExceptionHandler(), new ConsumerResponseAdvice()).build();
    }

    @Test
    void rejectsAuthorizeWhenTermsNotAgreed() throws Exception {
        mvc().perform(post("/open/nail/auth/wechat-mini/authorize")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Request-Id", "wx-auth-test-0001")
                .content("{\"siteKey\":\"wechat-mini\",\"code\":\"wx_code_01\",\"agreedTerms\":false}"))
            .andExpect(jsonPath("$.code").value(403))
            .andExpect(jsonPath("$.data.errorCode").value("NAIL_CONSUMER_CONSENT_REQUIRED"));
        verifyNoInteractions(authentication);
    }

    @Test
    void authorizesWechatAndRecordsProfileAudit() throws Exception {
        var site = new ConsumerProperties.Site();
        site.setTenantId("000000");
        site.setAppId("wx443c807f776974ca");
        when(sites.require("wechat-mini")).thenReturn(site);
        when(cipher.fingerprint(eq("network"), any())).thenReturn("net_hash_abc");
        when(authentication.loginWechat(eq("wechat-mini"), eq("wx_code_02"), any()))
            .thenReturn(new ConsumerSessions.SessionToken("10086", "X-Nail-Token", "tok_live_123", 7200));

        var idRow = new ConsumerSocialMapper.AdminBoundIdentityRow();
        idRow.setIdentityType("WECHAT_OPENID");
        idRow.setAppId("wx443c807f776974ca");
        idRow.setExternalHashMasked("a1b2c3****d4e5f6");
        when(socialMapper.adminListUserIdentities(10086L)).thenReturn(List.of(idRow));
        when(socialMapper.findDisplayName(10086L)).thenReturn("小露米VIP");

        var ext = new ConsumerSocialMapper.ProfileExtRow();
        ext.setAuthStatus("WECHAT_AUTHORIZED");
        ext.setAuthChannel("WECHAT_MINI_DEV");
        ext.setOpenidMasked("wx_a1b2c3****d4e5f6");
        ext.setLoginCount(1);
        ext.setAvatarUrl("/open/nail/media/av1.jpg");
        when(socialMapper.findProfileExt(10086L)).thenReturn(ext);

        mvc().perform(post("/open/nail/auth/wechat-mini/authorize")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Request-Id", "wx-auth-test-0002")
                .content("{\"siteKey\":\"wechat-mini\",\"code\":\"wx_code_02\",\"nickname\":\"小露米VIP\",\"avatarUrl\":\"/open/nail/media/av1.jpg\",\"agreedTerms\":true,\"termsVersion\":\"v1.0\",\"deviceInfo\":\"iPhone 15 · iOS 18\"}"))
            .andExpect(jsonPath("$.code").value(200))
            .andExpect(jsonPath("$.data.token").value("tok_live_123"))
            .andExpect(jsonPath("$.data.wechatAuthorized").value(true))
            .andExpect(jsonPath("$.data.authStatus").value("WECHAT_AUTHORIZED"))
            .andExpect(jsonPath("$.data.nickname").value("小露米VIP"));

        verify(socialMapper).updateDisplayName(10086L, "小露米VIP");
        verify(socialMapper).recordWechatAuthorization(
            eq(10086L), eq("000000"), eq("/open/nail/media/av1.jpg"), eq(""),
            eq("WECHAT_AUTHORIZED"), eq("WECHAT_MINI_DEV"), eq("wx_a1b2c3****d4e5f6"),
            anyString(), eq("iPhone 15 · iOS 18"), eq("v1.0"));
    }

    @Test
    void devMockGatewayGeneratesDeterministicOpenIdOnlyWhenEnabled() {
        var site = new ConsumerProperties.Site();
        site.setAppId("wx443c807f776974ca");
        var devGateway = new WechatMiniIdentityGateway(new ObjectMapper(), true);
        List<VerifiedIdentity> ids1 = devGateway.exchange(site, "dev_code_abc");
        List<VerifiedIdentity> ids2 = devGateway.exchange(site, "dev_code_abc");
        assertEquals(1, ids1.size());
        assertEquals(VerifiedIdentity.Type.WECHAT_OPENID, ids1.get(0).type());
        assertEquals(ids1.get(0).externalId(), ids2.get(0).externalId());

        var prodGateway = new WechatMiniIdentityGateway(new ObjectMapper(), false);
        assertThrows(NailBusinessException.class, () -> prodGateway.exchange(site, "dev_code_abc"));
    }
}
