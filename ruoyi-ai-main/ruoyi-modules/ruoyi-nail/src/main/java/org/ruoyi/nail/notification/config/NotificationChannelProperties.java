package org.ruoyi.nail.notification.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * External notification channel switches and templates. Credentials stay in SMS4J's own
 * configuration; subscribe-message templates are referenced by id, with the data field names
 * configurable because they are minted in the WeChat mini-program template, not in code.
 */
@Data
@ConfigurationProperties(prefix = "nail.notification.channels")
public class NotificationChannelProperties {

    private Sms sms = new Sms();

    private WechatSubscribe wechatSubscribe = new WechatSubscribe();

    @Data
    public static class Sms {
        private boolean enabled;
        /** SMS4J blend config id; distinct from the consumer login verification-code blend if needed. */
        private String configId;
        private String templateId;
        /** Template parameter name receiving the notification body text. */
        private String contentField = "content";
    }

    @Data
    public static class WechatSubscribe {
        private boolean enabled;
        private String templateId;
        private String page = "pages/order/index/index";
        /** formal / trial / developer */
        private String miniprogramState = "formal";
        /** Template field carrying the order number. */
        private String orderField = "character_string1";
        /** Template field carrying the status text (thing/phrase types). */
        private String statusField = "thing2";
    }
}
