package org.ruoyi.nail.consumer.provider;

import lombok.extern.slf4j.Slf4j;

/**
 * 本地联调通道：不调用任何运营商，只记录日志。
 *
 * <p>仅在 {@code nail.consumer.sms.provider=DEV} 时装配（见 ConsumerModuleConfiguration），
 * 生产配置不得开启。日志中的手机号做掩码处理，避免本地日志泄露完整号码。</p>
 */
@Slf4j
public class DevSmsCodeSender implements SmsCodeSender {
    private final boolean echoCode;

    public DevSmsCodeSender(boolean echoCode) { this.echoCode = echoCode; }

    @Override public String send(String phone, String code) {
        log.warn("[dev-sms] 未真实发送短信，验证码已生成本地联调用：phone={} code={}", mask(phone), code);
        return echoCode ? code : null;
    }

    private static String mask(String phone) {
        return phone != null && phone.matches("1[3-9][0-9]{9}") ? phone.substring(0, 3) + "****" + phone.substring(7) : "unknown";
    }
}