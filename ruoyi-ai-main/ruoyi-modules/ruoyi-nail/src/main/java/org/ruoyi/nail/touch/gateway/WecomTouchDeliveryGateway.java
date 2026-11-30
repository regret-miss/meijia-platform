package org.ruoyi.nail.touch.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.ruoyi.nail.reception.channel.ChannelOutboundMessage;
import org.ruoyi.nail.reception.channel.SendResult;
import org.ruoyi.nail.reception.channel.wecom.WecomChannelAdapter;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 企业微信触达投递网关：复用接待渠道 Adapter 的 kf send_msg 出站链路，
 * 携带触达任务幂等键（企微 msgid 去重窗口 5 分钟）。
 * 失败抛出异常交由 TouchDispatchJob 的重试/死信机制处理，与渠道无关。
 */
@Component
@Order(0)
public class WecomTouchDeliveryGateway implements TouchDeliveryGateway {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final WecomChannelAdapter adapter;

    public WecomTouchDeliveryGateway(WecomChannelAdapter adapter) {
        this.adapter = adapter;
    }

    @Override
    public boolean supports(String channelCode) {
        return WecomChannelAdapter.CHANNEL_CODE.equalsIgnoreCase(channelCode);
    }

    @Override
    public void deliver(TouchDeliveryCommand command) {
        JsonNode payload = parse(command.payloadJson());
        String externalUserId = payload.path("externalUserId").asText("");
        if (!StringUtils.hasText(externalUserId)) {
            throw new IllegalStateException("触达任务缺少企微 externalUserId，tenantId=" + command.tenantId()
                + " taskId=" + command.taskId());
        }
        SendResult result = adapter.send(new ChannelOutboundMessage(command.taskId(), command.tenantId(),
            externalUserId, "TEXT", contentFor(command.taskType()), command.idempotencyKey()));
        if (!result.success()) {
            throw new IllegalStateException("企微触达发送失败：" + result.failureReason());
        }
    }

    private String contentFor(String taskType) {
        return switch (taskType == null ? "" : taskType) {
            case "APPOINTMENT_24H" -> "温馨提示：您预约的美甲服务将于约 24 小时后开始，期待您的光临～如需改期请直接回复本消息。";
            case "APPOINTMENT_2H" -> "温馨提示：您预约的美甲服务约 2 小时后开始，路上注意安全哦～";
            case "REFILL_REMINDER" -> "您上次做的美甲差不多到补甲周期啦，最近有档期，需要的话直接回复本消息就能预约～";
            case "WAITLIST_NOTIFY" -> "好消息～您候补的美甲时段有空位啦，需要预约的话请尽快回复本消息，先到先得哦。";
            case "DORMANT_WAKEUP" -> "好久不见啦～最近店里上了新款式，老客户回来做甲有专属优惠，回复本消息就能预约～";
            default -> "来自门店的提醒，回复本消息即可与店员沟通。";
        };
    }

    private JsonNode parse(String payloadJson) {
        try {
            return MAPPER.readTree(payloadJson == null || payloadJson.isBlank() ? "{}" : payloadJson);
        } catch (Exception invalid) {
            throw new IllegalStateException("触达任务 payloadJson 不是有效 JSON");
        }
    }
}
