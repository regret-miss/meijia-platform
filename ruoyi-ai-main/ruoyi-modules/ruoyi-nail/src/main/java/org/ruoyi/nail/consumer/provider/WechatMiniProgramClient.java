package org.ruoyi.nail.consumer.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.ruoyi.nail.consumer.config.ConsumerProperties;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Minimal WeChat mini-program API client: cached access_token plus subscribe-message send.
 * Follows the {@code WecomTokenService} caching pattern (process-local, refresh 300s early);
 * returns raw errcodes so callers decide retry vs skip semantics, keeping this class free of
 * notification-domain imports.
 */
public class WechatMiniProgramClient {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int MAX_RESPONSE_CHARS = 16384;

    private final MpHttp http;
    private final ConcurrentHashMap<String, CachedToken> tokens = new ConcurrentHashMap<>();

    public WechatMiniProgramClient() {
        this(new JdkMpHttp());
    }

    /** Test seam: substitute the transport to fake WeChat API responses. */
    public WechatMiniProgramClient(MpHttp http) {
        this.http = http;
    }

    public String token(ConsumerProperties.Site site) {
        String key = site.getAppId() + ":" + fingerprint(site.getAppSecret());
        CachedToken cached = tokens.get(key);
        Instant now = Instant.now();
        if (cached != null && now.isBefore(cached.expiresAt())) {
            return cached.token();
        }
        synchronized (this) {
            cached = tokens.get(key);
            if (cached != null && now.isBefore(cached.expiresAt())) {
                return cached.token();
            }
            String url = "https://api.weixin.qq.com/cgi-bin/token?grant_type=client_credential"
                + "&appid=" + urlEncode(site.getAppId()) + "&secret=" + urlEncode(site.getAppSecret());
            JsonNode response = readJson(http.get(url), "token");
            String accessToken = response.path("access_token").asText("");
            if (accessToken.isBlank()) {
                throw new IllegalStateException("weixin token failed: errcode=" + response.path("errcode").asInt(-1));
            }
            long ttlSeconds = response.path("expires_in").asLong(7200);
            CachedToken refreshed = new CachedToken(accessToken, Instant.now().plusSeconds(Math.max(60, ttlSeconds - 300)));
            tokens.put(key, refreshed);
            return refreshed.token();
        }
    }

    /**
     * Sends one subscribe message; returns the WeChat errcode (0 = delivered). 43101 (user did not
     * subscribe) and 40003 (invalid openid) are expected caller-side skips, not transport errors.
     */
    public int sendSubscribe(ConsumerProperties.Site site, String openid, String templateId, String page,
        String miniprogramState, Map<String, String> dataFields) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("touser", openid);
            payload.put("template_id", templateId);
            payload.put("page", page);
            payload.put("miniprogram_state", miniprogramState);
            payload.put("lang", "zh_CN");
            Map<String, Object> data = new LinkedHashMap<>();
            dataFields.forEach((field, value) -> data.put(field, Map.of("value", value == null ? "" : value)));
            payload.put("data", data);
            String body = MAPPER.writeValueAsString(payload);
            String response = http.post(
                "https://api.weixin.qq.com/cgi-bin/message/subscribe/send?access_token=" + token(site), body);
            return readJson(response, "subscribe/send").path("errcode").asInt(-1);
        } catch (RuntimeException failure) {
            throw failure;
        } catch (Exception serialization) {
            throw new IllegalStateException("subscribe message serialization failed", serialization);
        }
    }

    /**
     * Exchanges a WeChat getPhoneNumber button one-time code for the verified pure phone number.
     */
    public String getPhoneNumber(ConsumerProperties.Site site, String phoneCode) {
        if (site == null || site.getAppId() == null || site.getAppId().isBlank()
            || site.getAppSecret() == null || site.getAppSecret().isBlank()
            || phoneCode == null || phoneCode.isBlank()) {
            return null;
        }
        try {
            String body = MAPPER.writeValueAsString(Map.of("code", phoneCode.trim()));
            String response = http.post(
                "https://api.weixin.qq.com/wxa/business/getuserphonenumber?access_token=" + token(site), body);
            JsonNode root = readJson(response, "getuserphonenumber");
            if (root.path("errcode").asInt(-1) != 0) {
                return null;
            }
            JsonNode info = root.path("phone_info");
            String pure = info.path("purePhoneNumber").asText("");
            if (!pure.isBlank()) return pure;
            String raw = info.path("phoneNumber").asText("");
            return raw.isBlank() ? null : raw;
        } catch (Exception ignored) {
            return null;
        }
    }

    private JsonNode readJson(String body, String api) {
        try {
            return MAPPER.readTree(body == null || body.isBlank() ? "{}" : body);
        } catch (Exception invalid) {
            throw new IllegalStateException("weixin " + api + " returned invalid json");
        }
    }

    private static String urlEncode(String value) {
        return java.net.URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    private static String fingerprint(String secret) {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
                .digest((secret == null ? "" : secret).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 8);
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is not available", impossible);
        }
    }

    private record CachedToken(String token, Instant expiresAt) {}

    /** Transport seam so tests can fake WeChat API responses without network access. */
    public interface MpHttp {
        String get(String url);

        String post(String url, String jsonBody);
    }

    /** JDK-HttpClient transport mirroring {@code WechatMiniIdentityGateway} timeouts. */
    public static class JdkMpHttp implements MpHttp {
        private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

        @Override
        public String get(String url) {
            return exchange(url, null);
        }

        @Override
        public String post(String url, String jsonBody) {
            return exchange(url, jsonBody);
        }

        private String exchange(String url, String jsonBody) {
            try {
                HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/json")
                    .GET();
                if (jsonBody != null) {
                    builder.POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8));
                }
                HttpResponse<String> response = client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
                String body = response.body() == null ? "" : response.body();
                if (response.statusCode() < 200 || response.statusCode() >= 300 || body.length() > MAX_RESPONSE_CHARS) {
                    throw new IllegalStateException("weixin api http " + response.statusCode());
                }
                return body;
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("weixin api call interrupted");
            } catch (java.io.IOException failure) {
                throw new IllegalStateException("weixin api call failed", failure);
            }
        }
    }
}
