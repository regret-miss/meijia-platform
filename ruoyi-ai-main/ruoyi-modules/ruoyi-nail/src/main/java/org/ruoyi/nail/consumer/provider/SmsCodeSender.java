package org.ruoyi.nail.consumer.provider;

/**
 * 验证码发送通道。
 *
 * <p>返回值只有 dev 回显通道（{@code nail.consumer.sms.provider=DEV} 且开启 {@code dev-echo-code}）
 * 才是验证码原文；真实通道一律返回 {@code null}，调用方不得假设它一定有值，
 * 也不能把它当作校验依据（校验始终走 {@link VerificationCodeStore}）。</p>
 */
public interface SmsCodeSender {
    String send(String phone, String code);
}