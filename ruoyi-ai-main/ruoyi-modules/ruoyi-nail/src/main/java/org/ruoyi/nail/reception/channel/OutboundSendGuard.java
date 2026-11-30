package org.ruoyi.nail.reception.channel;

import java.util.Date;

/**
 * 外呼守卫：在渠道适配器发送前检查渠道级约束（如微信客服 48 小时会话窗口）。
 *
 * <p>由 {@code ReceptionMessageWorker} 注入全部实现并逐一校验：
 * 任一守卫返回非 null 拒绝原因即中止发送，消息按失败落库（不再重试，由人工/恢复流程接管）。</p>
 */
public interface OutboundSendGuard {

    /**
     * @return null 表示允许发送；否则返回拒绝原因（需可安全落库，调用方会脱敏截断）
     */
    String rejectionReason(String tenantId, String channelCode, String externalUserId, Date now);
}