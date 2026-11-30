package org.ruoyi.nail.consumer.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.ruoyi.nail.consumer.config.ConsumerProperties;
import org.ruoyi.nail.consumer.domain.VerifiedIdentity;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/** Fixed official endpoint, bounded timeout, no redirects or blind retries of a one-time code. */
public class WechatMiniIdentityGateway implements WechatIdentityGateway {
    private final ObjectMapper json;
    private final HttpClient http;
    private final boolean devMockEnabled;

    public WechatMiniIdentityGateway(ObjectMapper json) {
        this(json, false);
    }

    public WechatMiniIdentityGateway(ObjectMapper json, boolean devMockEnabled) {
        this(json, HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER).build(), devMockEnabled);
    }

    WechatMiniIdentityGateway(ObjectMapper json, HttpClient http) {
        this(json, http, false);
    }

    WechatMiniIdentityGateway(ObjectMapper json, HttpClient http, boolean devMockEnabled) {
        this.json = json;
        this.http = http;
        this.devMockEnabled = devMockEnabled;
    }

    @Override public List<VerifiedIdentity> exchange(ConsumerProperties.Site site, String code) {
        if (code == null || code.isBlank()) {
            throw new NailBusinessException(NailErrorCode.CONSUMER_PROVIDER_UNAVAILABLE);
        }
        boolean hasRealCreds = site.getAppId() != null && !site.getAppId().isBlank()
            && site.getAppSecret() != null && !site.getAppSecret().isBlank();
        if (!hasRealCreds) {
            if (devMockEnabled) {
                String appId = (site.getAppId() != null && !site.getAppId().isBlank()) ? site.getAppId() : "wx443c807f776974ca";
                String devOpenId = "oDev_" + sha256Hex("lumi-wx-dev:" + appId + ":" + code.trim()).substring(0, 22);
                return List.of(new VerifiedIdentity(VerifiedIdentity.Type.WECHAT_OPENID, appId, devOpenId));
            }
            throw new NailBusinessException(NailErrorCode.CONSUMER_PROVIDER_UNAVAILABLE);
        }
        URI uri = URI.create("https://api.weixin.qq.com/sns/jscode2session?appid=" + encode(site.getAppId())
            + "&secret=" + encode(site.getAppSecret()) + "&js_code=" + encode(code) + "&grant_type=authorization_code");
        try {
            HttpResponse<String> response = http.send(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10))
                .GET().build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200 || response.body().length() > 16384) {
                throw new NailBusinessException(NailErrorCode.CONSUMER_PROVIDER_UNAVAILABLE);
            }
            return parse(site, json.readTree(response.body()));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new NailBusinessException(NailErrorCode.CONSUMER_PROVIDER_UNAVAILABLE);
        } catch (IOException failure) {
            throw new NailBusinessException(NailErrorCode.CONSUMER_PROVIDER_UNAVAILABLE);
        }
    }

    List<VerifiedIdentity> parse(ConsumerProperties.Site site, JsonNode result) {
        if (result == null || result.path("errcode").asInt(0) != 0 || !validId(result.path("openid"))) {
            throw new NailBusinessException(NailErrorCode.CONSUMER_VERIFICATION_FAILED);
        }
        List<VerifiedIdentity> identities = new ArrayList<>();
        identities.add(new VerifiedIdentity(VerifiedIdentity.Type.WECHAT_OPENID, site.getAppId(), result.get("openid").asText()));
        // UnionID belongs to the configured WeChat Open Platform, not to an arbitrary app supplied by the caller.
        if (validId(result.path("unionid")) && site.getOpenPlatformId() != null && !site.getOpenPlatformId().isBlank()) {
            identities.add(new VerifiedIdentity(VerifiedIdentity.Type.WECHAT_UNIONID, site.getOpenPlatformId(), result.get("unionid").asText()));
        }
        // session_key is deliberately neither stored nor returned.
        return List.copyOf(identities);
    }

    private static boolean validId(JsonNode value) {
        return value.isTextual() && !value.asText().isBlank() && value.asText().length() <= 128;
    }
    private static String encode(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }

    private static String sha256Hex(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }
}
