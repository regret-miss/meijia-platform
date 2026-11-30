package org.ruoyi.nail.consumer.controller;

import cn.dev33.satoken.annotation.SaIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.consumer.domain.ConsumerAccount;
import org.ruoyi.nail.consumer.security.ConsumerDataCipher;
import org.ruoyi.nail.consumer.security.ConsumerSessions;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.security.ConsumerWebConfiguration;
import org.ruoyi.nail.consumer.service.ConsumerAuthenticationService;
import org.ruoyi.nail.consumer.service.ConsumerIdentityService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

@SaIgnore
@RestController
@RequestMapping("/open/nail")
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "nail.consumer", name = "enabled", havingValue = "true")
public class ConsumerAuthController {
    private final ConsumerAuthenticationService authentication;
    private final ConsumerIdentityService identities;
    private final ConsumerDataCipher cipher;

    @PostMapping("/auth/wechat-mini/login")
    public R<ConsumerSessions.SessionToken> wechatLogin(@Valid @RequestBody WechatLogin request,
        @RequestHeader("X-Request-Id") String requestId, HttpServletRequest http) {
        return R.ok(authentication.loginWechat(request.siteKey(), request.code(), trace(requestId, http)));
    }

    @PostMapping("/auth/sms/send")
    public R<SmsSendResponse> sendCode(@Valid @RequestBody SmsSend request,
        @RequestHeader("X-Request-Id") String requestId, HttpServletRequest http) {
        return R.ok(new SmsSendResponse(
            authentication.sendLoginCode(request.siteKey(), request.phone(), trace(requestId, http))));
    }

    @PostMapping("/auth/sms/login")
    public R<ConsumerSessions.SessionToken> smsLogin(@Valid @RequestBody SmsLogin request,
        @RequestHeader("X-Request-Id") String requestId, HttpServletRequest http) {
        return R.ok(authentication.loginSms(request.siteKey(), request.phone(), request.code(), trace(requestId, http)));
    }

    @GetMapping("/me")
    public R<ConsumerProfile> me(@RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal) {
        return R.ok(ConsumerProfile.from(identities.requireActive(principal.consumerId())));
    }

    @PostMapping("/auth/refresh")
    public R<ConsumerSessions.SessionToken> refresh(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @RequestHeader("X-Request-Id") String requestId, HttpServletRequest http) {
        return R.ok(authentication.refresh(principal, trace(requestId, http)));
    }

    @PostMapping("/auth/logout")
    public R<Void> logout(@RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @RequestHeader("X-Request-Id") String requestId, HttpServletRequest http) {
        authentication.logout(principal, trace(requestId, http)); return R.ok();
    }

    @PostMapping("/me/identity-bindings/sms/send")
    public R<Void> sendBindingCode(@Valid @RequestBody Phone request,
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @RequestHeader("X-Request-Id") String requestId, HttpServletRequest http) {
        authentication.sendBindingCode(principal, request.phone(), trace(requestId, http));
        return R.ok();
    }

    @PostMapping("/me/identity-bindings")
    public R<ConsumerProfile> bindPhone(@Valid @RequestBody PhoneCode request,
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @RequestHeader("X-Request-Id") String requestId, HttpServletRequest http) {
        return R.ok(ConsumerProfile.from(authentication.bindPhone(principal, request.phone(), request.code(), trace(requestId, http))));
    }

    @PostMapping("/me/identity-bindings/wechat-mini")
    public R<ConsumerProfile> bindWechat(@Valid @RequestBody WechatLogin request,
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @RequestHeader("X-Request-Id") String requestId, HttpServletRequest http) {
        return R.ok(ConsumerProfile.from(authentication.bindWechat(principal, request.siteKey(), request.code(), trace(requestId, http))));
    }

    private ConsumerAuthenticationService.Trace trace(String requestId, HttpServletRequest request) {
        // Remote address only; do not trust caller-controlled X-Forwarded-For without a configured trusted proxy.
        return new ConsumerAuthenticationService.Trace(requestId, cipher.fingerprint("network", request.getRemoteAddr()));
    }

    public record WechatLogin(@NotBlank @Size(max = 64) String siteKey, @NotBlank @Size(max = 256) String code) { }
    public record SmsSend(@NotBlank @Size(max = 64) String siteKey, @NotBlank @Pattern(regexp = "1[3-9][0-9]{9}") String phone) { }
    public record SmsLogin(@NotBlank @Size(max = 64) String siteKey,
        @NotBlank @Pattern(regexp = "1[3-9][0-9]{9}") String phone, @NotBlank @Pattern(regexp = "[0-9]{6}") String code) { }
    public record Phone(@NotBlank @Pattern(regexp = "1[3-9][0-9]{9}") String phone) { }
    public record PhoneCode(@NotBlank @Pattern(regexp = "1[3-9][0-9]{9}") String phone,
        @NotBlank @Pattern(regexp = "[0-9]{6}") String code) { }

    /**
     * 验证码发送结果。只有 dev 回显通道会带 {@code devCode}；真实通道字段直接不出现在响应里，
     * 因此前端必须在字段缺失时按"等短信"处理。
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record SmsSendResponse(String devCode) { }

    public record ConsumerProfile(String consumerId, String displayName) {
        static ConsumerProfile from(ConsumerAccount account) { return new ConsumerProfile(account.getId().toString(), account.getDisplayName()); }
    }
}
