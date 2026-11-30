package org.ruoyi.nail.consumer.provider;

import lombok.RequiredArgsConstructor;
import org.dromara.sms4j.core.factory.SmsFactory;
import org.ruoyi.nail.consumer.config.ConsumerProperties;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import java.util.LinkedHashMap;

@RequiredArgsConstructor
public class Sms4jCodeSender implements SmsCodeSender {
    private final ConsumerProperties properties;

    /** 真实通道不回显验证码：返回 null 表示"没有可回显的验证码"。 */
    @Override public String send(String phone, String code) {
        if (properties.getSmsConfigId() == null || properties.getSmsTemplateId() == null) {
            throw new NailBusinessException(NailErrorCode.CONSUMER_PROVIDER_UNAVAILABLE);
        }
        try {
            var sender = SmsFactory.getSmsBlend(properties.getSmsConfigId());
            var parameters = new LinkedHashMap<String, String>();
            parameters.put("code", code);
            if (sender == null || !sender.sendMessage(phone, properties.getSmsTemplateId(), parameters).isSuccess()) {
                throw new NailBusinessException(NailErrorCode.CONSUMER_PROVIDER_UNAVAILABLE);
            }
            return null;
        } catch (RuntimeException failure) {
            // Provider response may contain phone, credentials or request contents.
            throw new NailBusinessException(NailErrorCode.CONSUMER_PROVIDER_UNAVAILABLE);
        }
    }
}
