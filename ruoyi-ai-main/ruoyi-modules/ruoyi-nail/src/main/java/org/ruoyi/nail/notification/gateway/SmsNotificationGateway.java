package org.ruoyi.nail.notification.gateway;

import lombok.extern.slf4j.Slf4j;
import org.dromara.sms4j.api.SmsBlend;
import org.dromara.sms4j.core.factory.SmsFactory;
import org.ruoyi.nail.consumer.service.ConsumerContactLookup;
import org.ruoyi.nail.notification.config.NotificationChannelProperties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.function.Function;

/**
 * SMS order notifications through the SMS4J blend already used for login codes. Missing phone or
 * provider config skips vs fails deliberately: no phone is a consumer property (skip), a missing
 * blend/provider rejection is an operator problem (retry through the outbox backoff). Exception
 * texts never contain the phone number.
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "nail.notification.channels.sms", name = "enabled", havingValue = "true")
public class SmsNotificationGateway implements NotificationChannelGateway {

    private final NotificationChannelProperties properties;
    private final ObjectProvider<ConsumerContactLookup> contacts;
    private final Function<String, SmsBlend> blender;

    public SmsNotificationGateway(NotificationChannelProperties properties,
        ObjectProvider<ConsumerContactLookup> contacts) {
        this(properties, contacts, SmsFactory::getSmsBlend);
    }

    SmsNotificationGateway(NotificationChannelProperties properties, ObjectProvider<ConsumerContactLookup> contacts,
        Function<String, SmsBlend> blender) {
        this.properties = properties;
        this.contacts = contacts;
        this.blender = blender;
    }

    @Override
    public boolean supports(String channel) {
        return "SMS".equals(channel);
    }

    @Override
    public void send(NotificationSendCommand command) {
        NotificationChannelProperties.Sms sms = properties.getSms();
        if (sms.getConfigId() == null || sms.getConfigId().isBlank()
            || sms.getTemplateId() == null || sms.getTemplateId().isBlank()) {
            throw new IllegalStateException("sms notification channel is not fully configured");
        }
        ConsumerContactLookup lookup = contacts.getIfAvailable();
        if (lookup == null) {
            throw new NotificationSkipException("consumer contacts module is disabled");
        }
        String phone = lookup.phone(command.consumerId());
        if (phone == null || phone.isBlank()) {
            throw new NotificationSkipException("consumer has no bound phone");
        }
        SmsBlend blend = blender.apply(sms.getConfigId());
        if (blend == null) {
            throw new IllegalStateException("sms blend is missing, configId=" + sms.getConfigId());
        }
        LinkedHashMap<String, String> parameters = new LinkedHashMap<>();
        parameters.put(sms.getContentField(), command.body());
        boolean delivered;
        try {
            delivered = blend.sendMessage(phone, sms.getTemplateId(), parameters).isSuccess();
        } catch (RuntimeException failure) {
            // Provider errors may echo the phone or credentials; rethrow only a masked reason.
            log.warn("sms notification provider error, channel send failed", failure);
            throw new IllegalStateException("sms provider rejected the message");
        }
        if (!delivered) {
            throw new IllegalStateException("sms provider reported delivery failure");
        }
    }
}
