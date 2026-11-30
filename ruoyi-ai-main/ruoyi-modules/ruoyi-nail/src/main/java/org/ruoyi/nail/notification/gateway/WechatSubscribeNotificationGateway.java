package org.ruoyi.nail.notification.gateway;

import lombok.extern.slf4j.Slf4j;
import org.ruoyi.nail.consumer.config.ConsumerProperties;
import org.ruoyi.nail.consumer.provider.WechatMiniProgramClient;
import org.ruoyi.nail.consumer.service.ConsumerContactLookup;
import org.ruoyi.nail.notification.config.NotificationChannelProperties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * WeChat mini-program subscribe-message notifications. One-time subscriptions cannot be queried
 * in advance, so a refusal (errcode 43101) or invalid openid (40003) is a final skip, while other
 * errcodes or transport failures retry through the outbox backoff. The site is resolved from the
 * server-owned consumer sites map by tenantId — never from client input.
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "nail.notification.channels.wechat-subscribe", name = "enabled", havingValue = "true")
public class WechatSubscribeNotificationGateway implements NotificationChannelGateway {

    private static final int ERR_USER_REFUSED = 43101;
    private static final int ERR_INVALID_OPENID = 40003;

    private final NotificationChannelProperties properties;
    private final ConsumerProperties consumerProperties;
    private final ObjectProvider<ConsumerContactLookup> contacts;
    private final WechatMiniProgramClient client;

    public WechatSubscribeNotificationGateway(NotificationChannelProperties properties,
        ConsumerProperties consumerProperties, ObjectProvider<ConsumerContactLookup> contacts) {
        this(properties, consumerProperties, contacts, new WechatMiniProgramClient());
    }

    WechatSubscribeNotificationGateway(NotificationChannelProperties properties,
        ConsumerProperties consumerProperties, ObjectProvider<ConsumerContactLookup> contacts,
        WechatMiniProgramClient client) {
        this.properties = properties;
        this.consumerProperties = consumerProperties;
        this.contacts = contacts;
        this.client = client;
    }

    @Override
    public boolean supports(String channel) {
        return "WECHAT_SUBSCRIBE".equals(channel);
    }

    @Override
    public void send(NotificationSendCommand command) {
        NotificationChannelProperties.WechatSubscribe config = properties.getWechatSubscribe();
        ConsumerProperties.Site site = siteForTenant(command.tenantId());
        if (site == null) {
            throw new NotificationSkipException("tenant has no wechat mini-program site");
        }
        ConsumerContactLookup lookup = contacts.getIfAvailable();
        if (lookup == null) {
            throw new NotificationSkipException("consumer contacts module is disabled");
        }
        String openid = lookup.openid(command.consumerId(), site.getAppId());
        if (openid == null || openid.isBlank()) {
            throw new NotificationSkipException("consumer has no openid for the site");
        }
        Map<String, String> dataFields = new LinkedHashMap<>();
        dataFields.put(config.getOrderField(), command.orderNo() == null ? "" : command.orderNo());
        dataFields.put(config.getStatusField(), command.title() == null ? "" : command.title());
        int errcode = client.sendSubscribe(site, openid, config.getTemplateId(), config.getPage(),
            config.getMiniprogramState(), dataFields);
        if (errcode == 0) {
            return;
        }
        if (errcode == ERR_USER_REFUSED || errcode == ERR_INVALID_OPENID) {
            throw new NotificationSkipException("subscribe message not receivable, errcode=" + errcode);
        }
        throw new IllegalStateException("subscribe message send failed, errcode=" + errcode);
    }

    private ConsumerProperties.Site siteForTenant(String tenantId) {
        return consumerProperties.getSites().values().stream()
            .filter(site -> site != null && site.isEnabled() && site.getAppId() != null && !site.getAppId().isBlank()
                && tenantId != null && tenantId.equals(site.getTenantId()))
            .findFirst()
            .orElse(null);
    }
}
