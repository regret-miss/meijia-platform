package org.ruoyi.nail.reception.channel.wecom;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Base64;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 企微 access_token 获取与进程内缓存。
 * P0 单实例部署下够用；多实例部署时把实现替换为 Redis 版本即可（接口不变）。
 * 提前 5 分钟刷新，避免边界过期导致发送失败。
 */
@Component
public class WecomTokenService {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final WecomHttp http;
    private final ConcurrentHashMap<String, CachedToken> tokens = new ConcurrentHashMap<>();

    public WecomTokenService(WecomHttp http) {
        this.http = http;
    }

    public String token(ReceptionProperties.WecomRoute route) {
        String key = route.getCorpId() + ":" + fingerprint(route.getKfSecret());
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
            String url = "https://qyapi.weixin.qq.com/cgi-bin/gettoken?corpid=" + urlEncode(route.getCorpId())
                + "&corpsecret=" + urlEncode(route.getKfSecret());
            JsonNode response = readJson(http.get(url), "gettoken");
            JsonNode accessToken = response.path("access_token");
            if (!accessToken.isTextual() || accessToken.asText().isBlank()) {
                throw new IllegalStateException("wecom gettoken failed: " + response.path("errmsg").asText(""));
            }
            long ttlSeconds = response.path("expires_in").asLong(7200);
            CachedToken refreshed = new CachedToken(accessToken.asText(),
                Instant.now().plusSeconds(Math.max(60, ttlSeconds - 300)));
            tokens.put(key, refreshed);
            return refreshed.token();
        }
    }

    private JsonNode readJson(String body, String api) {
        try {
            return MAPPER.readTree(body == null ? "{}" : body);
        } catch (Exception invalid) {
            throw new IllegalStateException("wecom " + api + " returned invalid json");
        }
    }

    private static String urlEncode(String value) {
        return java.net.URLEncoder.encode(value == null ? "" : value, java.nio.charset.StandardCharsets.UTF_8);
    }

    private static String fingerprint(String secret) {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
                .digest((secret == null ? "" : secret).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(digest, 0, 8);
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is not available", impossible);
        }
    }

    private record CachedToken(String token, Instant expiresAt) {
    }
}
