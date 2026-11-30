package org.ruoyi.nail.consumer.controller;

import cn.dev33.satoken.annotation.SaIgnore;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.consumer.config.ConsumerProperties;
import org.ruoyi.nail.consumer.provider.WechatMiniProgramClient;
import org.ruoyi.nail.consumer.security.ConsumerDataCipher;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.security.ConsumerSessions;
import org.ruoyi.nail.consumer.security.ConsumerSiteResolver;
import org.ruoyi.nail.consumer.security.ConsumerWebConfiguration;
import org.ruoyi.nail.consumer.service.ConsumerAuthenticationService;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.social.mapper.ConsumerSocialMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 微信小程序完整授权登录与授权状态查询入口。
 * 位于 {@code org.ruoyi.nail.consumer.controller} 以完整接入 {@link ConsumerExceptionHandler} 与
 * {@link ConsumerResponseAdvice} 统一消费者契约，并将微信头像/昵称/手机号/协议版本/设备信息与登录统计落库供后台管理审计。
 */
@SaIgnore
@RestController
@RequestMapping("/open/nail/auth")
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "nail.consumer", name = "enabled", havingValue = "true")
public class ConsumerWechatAuthController {
    private static final String DEFAULT_SITE_KEY = "wechat-mini";
    private static final String DEFAULT_TERMS_VERSION = "v1.0";

    private final ConsumerAuthenticationService authentication;
    private final ConsumerSiteResolver sites;
    private final ConsumerDataCipher cipher;
    private final ConsumerSocialMapper socialMapper;
    private final WechatMiniProgramClient wechatMiniClient = new WechatMiniProgramClient();

    @PostMapping("/wechat-mini/authorize")
    public R<WechatAuthorizeResponse> authorize(
        @Valid @RequestBody WechatAuthorizeRequest body,
        @RequestHeader("X-Request-Id") String requestId,
        HttpServletRequest http) {
        if (!Boolean.TRUE.equals(body.agreedTerms())) {
            throw new NailBusinessException(NailErrorCode.CONSUMER_CONSENT_REQUIRED, "请先阅读并同意用户服务协议与隐私政策");
        }
        String siteKey = (body.siteKey() == null || body.siteKey().isBlank()) ? DEFAULT_SITE_KEY : body.siteKey().trim();
        ConsumerProperties.Site site = sites.require(siteKey);
        String remoteAddr = http.getRemoteAddr();
        var trace = new ConsumerAuthenticationService.Trace(requestId, cipher.fingerprint("network", remoteAddr));

        ConsumerSessions.SessionToken session = authentication.loginWechat(siteKey, body.code(), trace);
        long consumerId = Long.parseLong(session.consumerId());

        String resolvedPhone = "";
        if (body.phoneCode() != null && !body.phoneCode().isBlank()) {
            String phone = wechatMiniClient.getPhoneNumber(site, body.phoneCode());
            if (phone != null && !phone.isBlank()) {
                resolvedPhone = phone.trim();
            }
        }

        if (body.nickname() != null && !body.nickname().isBlank()) {
            socialMapper.updateDisplayName(consumerId, body.nickname().trim());
        }

        boolean hasRealSecret = site.getAppId() != null && !site.getAppId().isBlank()
            && site.getAppSecret() != null && !site.getAppSecret().isBlank();
        String authChannel = hasRealSecret ? "WECHAT_MINI" : "WECHAT_MINI_DEV";
        String openidMasked = resolveMaskedOpenId(consumerId);
        String avatarUrl = body.avatarUrl() == null ? "" : body.avatarUrl().trim();
        String deviceInfo = body.deviceInfo() == null ? "" : truncate(body.deviceInfo().trim(), 120);
        String termsVersion = (body.termsVersion() == null || body.termsVersion().isBlank())
            ? DEFAULT_TERMS_VERSION : truncate(body.termsVersion().trim(), 32);

        socialMapper.recordWechatAuthorization(
            consumerId,
            site.getTenantId(),
            avatarUrl,
            resolvedPhone,
            "WECHAT_AUTHORIZED",
            authChannel,
            openidMasked,
            maskIp(remoteAddr),
            deviceInfo,
            termsVersion
        );

        String displayName = socialMapper.findDisplayName(consumerId);
        ConsumerSocialMapper.ProfileExtRow ext = socialMapper.findProfileExt(consumerId);
        List<ConsumerSocialMapper.AdminBoundIdentityRow> bound = socialMapper.adminListUserIdentities(consumerId);

        return R.ok(new WechatAuthorizeResponse(
            session.consumerId(),
            session.tokenName(),
            session.token(),
            session.expiresIn(),
            true,
            ext != null ? ext.getAuthStatus() : "WECHAT_AUTHORIZED",
            ext != null ? ext.getAuthChannel() : authChannel,
            ext != null ? ext.getOpenidMasked() : openidMasked,
            ext != null ? ext.getAuthorizedAt() : LocalDateTime.now(),
            ext != null ? ext.getLastLoginAt() : LocalDateTime.now(),
            ext != null && ext.getLoginCount() != null ? ext.getLoginCount() : 1,
            termsVersion,
            displayName != null && !displayName.isBlank() && !"新用户".equals(displayName) ? displayName : "小甲",
            ext != null ? ext.getAvatarUrl() : avatarUrl,
            ext != null ? ext.getPhone() : resolvedPhone,
            bound
        ));
    }

    @GetMapping("/status")
    public R<AuthStatusResponse> status(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal) {
        long consumerId = principal.consumerId();
        String displayName = socialMapper.findDisplayName(consumerId);
        ConsumerSocialMapper.ProfileExtRow ext = socialMapper.findProfileExt(consumerId);
        List<ConsumerSocialMapper.AdminBoundIdentityRow> bound = socialMapper.adminListUserIdentities(consumerId);

        boolean hasWechatIdentity = bound.stream().anyMatch(i ->
            "WECHAT_OPENID".equals(i.getIdentityType()) || "WECHAT_UNIONID".equals(i.getIdentityType()));
        String authStatus = (ext != null && ext.getAuthStatus() != null && !ext.getAuthStatus().isBlank())
            ? ext.getAuthStatus()
            : (hasWechatIdentity ? "WECHAT_AUTHORIZED" : "GUEST");
        boolean wechatAuthorized = "WECHAT_AUTHORIZED".equals(authStatus);

        return R.ok(new AuthStatusResponse(
            String.valueOf(consumerId),
            displayName != null && !displayName.isBlank() && !"新用户".equals(displayName) ? displayName : "小甲",
            ext != null && ext.getAvatarUrl() != null ? ext.getAvatarUrl() : "",
            ext != null && ext.getPhone() != null ? ext.getPhone() : "",
            wechatAuthorized,
            authStatus,
            ext != null && ext.getAuthChannel() != null ? ext.getAuthChannel() : "",
            ext != null && ext.getOpenidMasked() != null && !ext.getOpenidMasked().isBlank()
                ? ext.getOpenidMasked() : resolveMaskedOpenId(consumerId),
            ext != null ? ext.getAuthorizedAt() : null,
            ext != null ? ext.getLastLoginAt() : null,
            ext != null && ext.getLoginCount() != null ? ext.getLoginCount() : 0,
            ext != null && ext.getAgreedTermsVersion() != null ? ext.getAgreedTermsVersion() : "",
            bound
        ));
    }

    @PostMapping("/wechat-mini/phone")
    public R<BindPhoneResponse> bindWechatPhone(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @Valid @RequestBody WechatPhoneRequest body,
        @RequestHeader("X-Request-Id") String requestId,
        HttpServletRequest http) {
        ConsumerProperties.Site site = sites.require(principal.siteKey());
        String phone = wechatMiniClient.getPhoneNumber(site, body.phoneCode());
        if (phone == null || phone.isBlank()) {
            throw new NailBusinessException(NailErrorCode.CONSUMER_PROVIDER_UNAVAILABLE,
                "未配置微信 AppSecret 或手机号授权凭证已过期，请在个人档案中手动填写联系电话");
        }
        socialMapper.updateProfilePhone(principal.consumerId(), principal.tenantId(), phone);
        socialMapper.insertAdminAuthAudit(
            IdWorker.getId(),
            principal.consumerId(),
            principal.tenantId(),
            "BIND",
            "WECHAT_PHONE",
            "SUCCESS",
            requestId,
            cipher.fingerprint("network", http.getRemoteAddr())
        );
        return R.ok(new BindPhoneResponse(phone, maskPhone(phone)));
    }

    private String resolveMaskedOpenId(long consumerId) {
        List<ConsumerSocialMapper.AdminBoundIdentityRow> list = socialMapper.adminListUserIdentities(consumerId);
        for (var row : list) {
            if ("WECHAT_OPENID".equals(row.getIdentityType()) && row.getExternalHashMasked() != null) {
                return "wx_" + row.getExternalHashMasked();
            }
        }
        return "";
    }

    private static String maskIp(String ip) {
        if (ip == null || ip.isBlank()) return "";
        String[] parts = ip.trim().split("\\.");
        if (parts.length == 4) {
            return parts[0] + "." + parts[1] + ".*.*";
        }
        return ip.length() > 16 ? ip.substring(0, 8) + "****" : ip;
    }

    private static String maskPhone(String phone) {
        if (phone == null || phone.length() < 7) return phone == null ? "" : phone;
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }

    public record WechatAuthorizeRequest(
        @Size(max = 64) String siteKey,
        @NotBlank @Size(max = 256) String code,
        @Size(max = 80) String nickname,
        @Size(max = 512) String avatarUrl,
        @Size(max = 256) String phoneCode,
        Boolean agreedTerms,
        @Size(max = 32) String termsVersion,
        @Size(max = 128) String deviceInfo
    ) {}

    public record WechatPhoneRequest(@NotBlank @Size(max = 256) String phoneCode) {}

    public record BindPhoneResponse(String phone, String phoneMasked) {}

    public record WechatAuthorizeResponse(
        String consumerId,
        String tokenName,
        String token,
        long expiresIn,
        boolean wechatAuthorized,
        String authStatus,
        String authChannel,
        String openidMasked,
        LocalDateTime authorizedAt,
        LocalDateTime lastLoginAt,
        int loginCount,
        String agreedTermsVersion,
        String nickname,
        String avatarUrl,
        String phone,
        List<ConsumerSocialMapper.AdminBoundIdentityRow> identities
    ) {}

    public record AuthStatusResponse(
        String consumerId,
        String nickname,
        String avatarUrl,
        String phone,
        boolean wechatAuthorized,
        String authStatus,
        String authChannel,
        String openidMasked,
        LocalDateTime authorizedAt,
        LocalDateTime lastLoginAt,
        int loginCount,
        String agreedTermsVersion,
        List<ConsumerSocialMapper.AdminBoundIdentityRow> identities
    ) {}
}
