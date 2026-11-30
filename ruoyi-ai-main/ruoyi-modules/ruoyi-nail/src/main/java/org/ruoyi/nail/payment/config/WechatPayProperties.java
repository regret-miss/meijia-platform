package org.ruoyi.nail.payment.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * WeChat Pay merchant routes. Credentials only arrive through environment variables; the
 * {@code privateKey} value is the full PKCS#8 PEM text of the merchant API certificate key.
 * Each route is one merchant bound to one tenant; routes are keyed by an arbitrary route key
 * that also scopes the callback URL ({@code /nail/payments/wechat/{routeKey}/notify}).
 */
@Data
@ConfigurationProperties(prefix = "nail.payment.wechat")
public class WechatPayProperties {

    /** Master switch; the WECHAT provider bean only exists when this is true. */
    private boolean enabled = false;

    private Map<String, Route> routes = new LinkedHashMap<>();

    @Data
    public static class Route {
        private String tenantId;
        private String mchId;
        private String merchantSerialNo;
        private String privateKey;
        private String apiV3Key;
        private String appId;
        private String notifyUrl;
    }
}
