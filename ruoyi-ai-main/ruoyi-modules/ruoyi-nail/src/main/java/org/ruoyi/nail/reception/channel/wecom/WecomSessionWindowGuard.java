package org.ruoyi.nail.reception.channel.wecom;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.reception.channel.OutboundSendGuard;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.domain.NailChannelMessage;
import org.ruoyi.nail.reception.mapper.NailChannelMessageMapper;
import org.springframework.stereotype.Component;

import java.util.Date;

/**
 * 微信客服 48 小时会话窗口守卫。
 *
 * <p>企微 kf send_msg 只允许在客户最后一次来信后的会话窗口内主动外呼，
 * 超窗发送会被企微直接拒绝。积压/重试超过窗口期的消息在这里拦截并落库
 * 失败原因，避免无意义的重试与企微错误码抖动。</p>
 *
 * <p>仅作用于 WECOM 渠道；其他渠道（如 Mock）不受此约束。</p>
 */
@Component
@RequiredArgsConstructor
public class WecomSessionWindowGuard implements OutboundSendGuard {

    private static final String CHANNEL_CODE = WecomChannelAdapter.CHANNEL_CODE;

    private final NailChannelMessageMapper messageMapper;
    private final ReceptionProperties properties;

    @Override
    public String rejectionReason(String tenantId, String channelCode, String externalUserId, Date now) {
        if (!CHANNEL_CODE.equals(channelCode) || tenantId == null || externalUserId == null) {
            return null;
        }
        Date cutoff = Date.from(now.toInstant().minus(properties.getWecomSessionWindow()));
        Long recentInbound = messageMapper.selectCount(Wrappers.<NailChannelMessage>lambdaQuery()
            .eq(NailChannelMessage::getTenantId, tenantId)
            .eq(NailChannelMessage::getChannelCode, CHANNEL_CODE)
            .eq(NailChannelMessage::getExternalUserId, externalUserId)
            .eq(NailChannelMessage::getDirection, "INBOUND")
            .ge(NailChannelMessage::getReceivedTime, cutoff)
            .last("limit 1"));
        return recentInbound != null && recentInbound > 0
            ? null
            : "wecom-session-window-expired";
    }
}