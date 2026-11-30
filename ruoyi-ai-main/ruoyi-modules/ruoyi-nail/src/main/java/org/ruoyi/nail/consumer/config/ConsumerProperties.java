package org.ruoyi.nail.consumer.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.LinkedHashMap;
import java.util.Map;

/** Consumer ingress is disabled until keys and server-owned site mappings are configured. */
@Getter
@Setter
@ConfigurationProperties("nail.consumer")
public class ConsumerProperties {
    private boolean enabled;
    private String encryptionKey;
    private String indexKey;
    private long sessionSeconds = 7200;
    private String smsConfigId;
    private String smsTemplateId;
    private Sms sms = new Sms();
    private Wechat wechat = new Wechat();
    private int privacyExportHours = 24;
    private java.util.List<String> privacyRequiredDomains = java.util.List.of("consumer", "consumer-merge", "experience");
    private java.util.List<String> mergeRequiredDomains = java.util.List.of("experience");
    private Map<String, Site> sites = new LinkedHashMap<>();

    @Getter
    @Setter
    public static class Site {
        private String tenantId;
        private String appId;
        private String appSecret;
        private String openPlatformId;
        private boolean enabled = true;
    }

    /** 验证码通道选择；只有本地联调可以离开 SMS4J。 */
    @Getter
    @Setter
    public static class Sms {
        /** SMS4J（默认，真实发送）或 DEV（不真实发送，仅本地联调）。生产配置只能是 SMS4J。 */
        private Provider provider = Provider.SMS4J;
        /** 仅 DEV 通道生效：是否把验证码回显给调用方。生产环境必须保持 false。 */
        private boolean devEchoCode;
        /**
         * 生产逃生开关：prod profile 下 provider=DEV 或 devEchoCode=true 默认拒绝启动，仅本地用 prod
         * profile 联调时才允许显式置 true；生产部署必须保持 false。
         */
        private boolean allowDevInProd;

        public enum Provider { SMS4J, DEV }
    }

    /** 微信小程序授权联调配置；生产环境禁止开启 devMockEnabled。 */
    @Getter
    @Setter
    public static class Wechat {
        private boolean devMockEnabled;
        private boolean allowDevInProd;
    }
}
