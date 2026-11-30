package org.ruoyi.nail.reception.tool;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.customer.domain.NailChannelUser;
import org.ruoyi.nail.customer.mapper.NailChannelUserMapper;
import org.ruoyi.nail.fulfillment.service.FulfillmentService;
import org.ruoyi.nail.reception.domain.NailConversation;
import org.ruoyi.nail.reception.mapper.NailConversationMapper;
import org.ruoyi.nail.reception.rag.KnowledgeEvidence;
import org.ruoyi.nail.trade.domain.NailOrder;
import org.ruoyi.nail.trade.service.OrderService;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 消费者订单、手工制作轮次、质检与物流进度查询工具。
 *
 * <p>数据权限边界：</p>
 * <ul>
 *   <li>当会话来自内嵌小程序/H5（{@code externalUserId = "consumer:" + consumerId}）时，
 *       自动查询该消费者名下的最新订单（或客户消息中指定的订单号），<strong>严格校验 consumerId 归属</strong>；</li>
 *   <li>当会话来自外部渠道（如公众号 / 企业微信 KF）时，支持客户在消息中提供订单号（如 {@code NO189...}）
 *       查询该笔订单的脱敏状态（不含收货地址、手机号等隐私信息）。</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
public class OrderQueryTool implements ReceptionTool {

    private static final Pattern ORDER_NO_PATTERN = Pattern.compile("(?i)NO(\\d{1,22})");
    private static final Pattern BUSINESS_ORDER_NO_PATTERN = Pattern.compile("(?i)\\b([A-Z]{2,4}\\d{4,22})\\b");
    private static final Pattern RAW_ID_PATTERN = Pattern.compile("(?<!\\d)(\\d{15,20})(?!\\d)");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("MM-dd HH:mm");

    private static final Map<String, String> ORDER_STATUS_LABELS = Map.of(
        "PENDING_PAYMENT", "待支付",
        "CONFIRMED", "已确认待制作",
        "PRODUCING", "美甲师手工制作中",
        "QUALITY_CHECK", "质检审核中",
        "READY_TO_SHIP", "质检通过待发货",
        "SHIPPED", "已发货运输中",
        "RECEIVED", "已签收",
        "COMPLETED", "已完成",
        "CANCELLED", "已取消",
        "CLOSED", "已关闭"
    );

    private static final Map<String, String> LOGISTICS_LABELS = Map.of(
        "PICKED_UP", "已揽收",
        "IN_TRANSIT", "运输中",
        "OUT_FOR_DELIVERY", "派送中",
        "DELIVERED", "已签收",
        "EXCEPTION", "物流异常",
        "RETURNED", "已退回"
    );

    private static final Map<String, String> AFTER_SALE_LABELS = Map.ofEntries(
        Map.entry("APPLIED", "售后申请待审核"),
        Map.entry("OPEN", "售后申请处理中"),
        Map.entry("PROCESSING", "售后处理中"),
        Map.entry("UNDER_REVIEW", "售后审核中"),
        Map.entry("APPROVED", "售后已同意"),
        Map.entry("REJECTED", "售后已驳回"),
        Map.entry("REFUNDED", "已完成退款"),
        Map.entry("RESOLVED", "售后已解决"),
        Map.entry("CLOSED", "售后已完结")
    );

    private final OrderService orderService;
    private final FulfillmentService fulfillmentService;
    private final NailConversationMapper conversationMapper;
    private final NailChannelUserMapper channelUserMapper;

    @Override
    public ReceptionCapability capability() {
        return ReceptionCapability.QUERY_ORDER;
    }

    @Override
    public ReceptionToolResult execute(ReceptionToolRequest request) {
        String tenantId = request.tenantId();
        String question = request.question() == null ? "" : request.question();
        Long consumerId = resolveConsumerId(tenantId, request.customerId());
        Long explicitOrderId = extractOrderId(question);
        String explicitOrderNo = extractOrderNo(question);

        if (consumerId != null) {
            NailOrder ownedOrder = findOwnedOrder(tenantId, consumerId, explicitOrderId, explicitOrderNo);
            if (ownedOrder != null) {
                return new ReceptionToolResult(
                    formatSingleOrderDetail(tenantId, ownedOrder, false),
                    List.of(orderCard(ownedOrder)));
            }
            List<NailOrder> orders = orderService.listByConsumer(tenantId, consumerId, 3);
            if (orders == null || orders.isEmpty()) {
                return new ReceptionToolResult(
                    "经查询，您当前账号下还没有定制穿戴甲订单记录。您可以前往「穿戴甲展厅」或「AI 灵感工坊」选购下单哦！",
                    List.of());
            }
            StringBuilder sb = new StringBuilder("为您查到您账号下的最新订单进度：\n");
            for (int i = 0; i < orders.size(); i++) {
                NailOrder order = orders.get(i);
                if (i == 0) {
                    sb.append(formatSingleOrderDetail(tenantId, order, false));
                } else {
                    sb.append("\n- 历史订单 ").append(order.getOrderNo())
                        .append("：").append(statusLabel(order.getOrderStatus()))
                        .append("（合计 ").append(yuan(order.getTotalAmount())).append(" 元）");
                }
            }
            return new ReceptionToolResult(sb.toString().trim(), List.of(orderCard(orders.get(0))));
        }

        // 外部渠道（公众号/企微未绑定 consumerId）：仅返回脱敏履约状态，隐藏订单金额与完整运单号
        NailOrder externalOrder = findExternalOrder(tenantId, explicitOrderId, explicitOrderNo);
        if (externalOrder != null) {
            return new ReceptionToolResult(formatSingleOrderDetail(tenantId, externalOrder, true), List.of());
        }
        if (explicitOrderId != null || explicitOrderNo != null) {
            String displayNo = explicitOrderNo != null ? explicitOrderNo : ("NO" + explicitOrderId);
            return new ReceptionToolResult(
                "未查到订单号 " + displayNo + " 的记录，请核对订单号是否正确，或直接点击「转人工」由店员帮您核查。",
                List.of());
        }

        return new ReceptionToolResult(
            "请发送您的订单编号（例如 NO 开头的编号），或在小程序「我的 -> 24h AI 客服」中登录后直接查询订单、手工制作轮次与顺丰物流轨迹。",
            List.of());
    }

    private NailOrder findOwnedOrder(String tenantId, Long consumerId, Long explicitOrderId, String explicitOrderNo) {
        if (explicitOrderId != null) {
            try {
                return orderService.requireOwned(tenantId, consumerId, explicitOrderId);
            } catch (RuntimeException ignored) {
            }
        }
        if (explicitOrderNo != null) {
            try {
                NailOrder byNo = orderService.findByOrderNo(tenantId, explicitOrderNo);
                if (byNo != null && consumerId.equals(byNo.getConsumerId())) {
                    return byNo;
                }
            } catch (RuntimeException ignored) {
            }
        }
        return null;
    }

    private NailOrder findExternalOrder(String tenantId, Long explicitOrderId, String explicitOrderNo) {
        if (explicitOrderId != null) {
            try {
                return orderService.requireTenant(tenantId, explicitOrderId);
            } catch (RuntimeException ignored) {
            }
        }
        if (explicitOrderNo != null) {
            try {
                return orderService.findByOrderNo(tenantId, explicitOrderNo);
            } catch (RuntimeException ignored) {
            }
        }
        return null;
    }

    private String formatSingleOrderDetail(String tenantId, NailOrder order, boolean maskedForExternal) {
        StringBuilder sb = new StringBuilder();
        sb.append("【订单 ").append(order.getOrderNo()).append("】\n");
        if (maskedForExternal) {
            sb.append("• 当前状态：").append(statusLabel(order.getOrderStatus())).append("\n");
        } else {
            sb.append("• 当前状态：").append(statusLabel(order.getOrderStatus()))
                .append("（订单金额 ").append(yuan(order.getTotalAmount())).append(" 元）\n");
            if (order.getAfterSaleStatus() != null && !order.getAfterSaleStatus().isBlank()
                && !"NONE".equalsIgnoreCase(order.getAfterSaleStatus())) {
                sb.append("• 售后进度：").append(AFTER_SALE_LABELS.getOrDefault(
                    order.getAfterSaleStatus(), order.getAfterSaleStatus())).append("\n");
            }
        }

        try {
            FulfillmentService.ConsumerProductionView prod = fulfillmentService.consumerProduction(tenantId, order.getId());
            if (prod != null) {
                sb.append("• 制作进度：第 ").append(prod.round() == null ? 1 : prod.round())
                    .append(" 轮手工制作（").append(statusLabel(prod.status())).append("）");
                if (prod.progress() != null && !prod.progress().isEmpty()) {
                    var latestNode = prod.progress().get(prod.progress().size() - 1);
                    sb.append("，最新工序：").append(latestNode.node());
                    if (latestNode.note() != null && !latestNode.note().isBlank()) {
                        sb.append("（").append(latestNode.note()).append("）");
                    }
                }
                if (prod.inspections() != null && !prod.inspections().isEmpty()) {
                    var latestQc = prod.inspections().get(prod.inspections().size() - 1);
                    sb.append("，质检结果：").append("PASS".equals(latestQc.result()) ? "已通过" : "重工微调中");
                }
                sb.append("\n");
            } else if ("CONFIRMED".equals(order.getOrderStatus())) {
                sb.append("• 制作进度：订单已确认，正在为您安排非遗美甲师排产制作\n");
            }
        } catch (RuntimeException ignored) {
            // 制作信息读取异常不阻断基础订单状态展示
        }

        try {
            FulfillmentService.ConsumerShipmentView ship = fulfillmentService.consumerShipment(tenantId, order.getId());
            if (ship != null) {
                String tracking = ship.trackingNo() == null ? "-"
                    : (maskedForExternal ? maskTrackingNo(ship.trackingNo()) : ship.trackingNo());
                sb.append("• 物流信息：").append(ship.carrierCode() == null ? "快递" : ship.carrierCode())
                    .append(" 运单号 ").append(tracking)
                    .append("（").append(logisticsLabel(ship.status())).append("）");
                if (!maskedForExternal && ship.events() != null && !ship.events().isEmpty()) {
                    var latestEvent = ship.events().get(ship.events().size() - 1);
                    sb.append("\n  最新轨迹 [").append(formatTime(latestEvent.eventTime())).append("] ")
                        .append(logisticsLabel(latestEvent.status()));
                    if (latestEvent.description() != null && !latestEvent.description().isBlank()) {
                        sb.append("：").append(latestEvent.description());
                    }
                }
                sb.append("\n");
            } else if (!"PENDING_PAYMENT".equals(order.getOrderStatus()) && !"CANCELLED".equals(order.getOrderStatus())) {
                sb.append("• 物流信息：穿戴甲质检通过后将第一时间为您寄出并更新运单号\n");
            }
        } catch (RuntimeException ignored) {
            // 物流信息读取异常不阻断
        }
        if (maskedForExternal) {
            sb.append("• 如需查看完整运单号与订单金额，请前往小程序「我的 -> 订单」核验登录查看。");
        }
        return sb.toString().trim();
    }

    private static String extractOrderNo(String question) {
        if (question == null || question.isBlank()) {
            return null;
        }
        Matcher m = BUSINESS_ORDER_NO_PATTERN.matcher(question);
        return m.find() ? m.group(1).toUpperCase(java.util.Locale.ROOT) : null;
    }

    private static String maskTrackingNo(String trackingNo) {
        if (trackingNo == null || trackingNo.length() <= 6) {
            return "****";
        }
        return trackingNo.substring(0, 2) + "****" + trackingNo.substring(trackingNo.length() - 4);
    }

    private static KnowledgeEvidence orderCard(NailOrder order) {
        String orderNo = order.getOrderNo() == null ? ("NO" + order.getId()) : order.getOrderNo();
        String statusText = statusLabel(order.getOrderStatus());
        String amountText = "¥" + yuan(order.getTotalAmount());
        String meta = "{\"orderId\":" + (order.getId() == null ? 0L : order.getId())
            + ",\"orderNo\":\"" + orderNo.replace("\"", "\\\"")
            + "\",\"statusLabel\":\"" + statusText.replace("\"", "\\\"")
            + "\",\"amount\":\"" + amountText + "\"}";
        return new KnowledgeEvidence(order.getId() == null ? -20L : order.getId(), 1,
            orderNo, meta, "CARD_ORDER", 1.0D);
    }

    private Long resolveConsumerId(String tenantId, Long conversationOrCustomerId) {
        Long convId = conversationOrCustomerId != null
            ? conversationOrCustomerId
            : ReceptionTenantContext.currentConversationId();
        if (convId == null || tenantId == null) {
            return null;
        }
        try {
            NailConversation conv = conversationMapper.selectOne(Wrappers.<NailConversation>lambdaQuery()
                .eq(NailConversation::getTenantId, tenantId)
                .eq(NailConversation::getId, convId)
                .last("limit 1"), false);
            if (conv == null || conv.getChannelUserId() == null) {
                return null;
            }
            NailChannelUser user = channelUserMapper.selectOne(Wrappers.<NailChannelUser>lambdaQuery()
                .eq(NailChannelUser::getTenantId, tenantId)
                .eq(NailChannelUser::getId, conv.getChannelUserId())
                .last("limit 1"), false);
            if (user == null || user.getExternalUserId() == null) {
                return null;
            }
            String ext = user.getExternalUserId().trim();
            if (ext.startsWith("consumer:")) {
                return Long.parseLong(ext.substring("consumer:".length()).trim());
            }
            return null;
        } catch (RuntimeException invalid) {
            return null;
        }
    }

    private static Long extractOrderId(String question) {
        if (question == null || question.isBlank()) {
            return null;
        }
        Matcher noMatcher = ORDER_NO_PATTERN.matcher(question);
        if (noMatcher.find()) {
            try {
                return Long.parseLong(noMatcher.group(1));
            } catch (NumberFormatException ignored) {
            }
        }
        Matcher idMatcher = RAW_ID_PATTERN.matcher(question);
        if (idMatcher.find()) {
            try {
                return Long.parseLong(idMatcher.group(1));
            } catch (NumberFormatException ignored) {
            }
        }
        return null;
    }

    private static String statusLabel(String status) {
        if (status == null || status.isBlank()) return "处理中";
        return ORDER_STATUS_LABELS.getOrDefault(status, status);
    }

    private static String logisticsLabel(String status) {
        if (status == null || status.isBlank()) return "运输中";
        return LOGISTICS_LABELS.getOrDefault(status, ORDER_STATUS_LABELS.getOrDefault(status, status));
    }

    private static String formatTime(Date date) {
        if (date == null) return "-";
        return date.toInstant().atZone(ZoneId.systemDefault()).format(TIME_FMT);
    }

    private static String yuan(Long cent) {
        long value = cent == null ? 0L : cent;
        return BigDecimal.valueOf(value, 2).stripTrailingZeros()
            .setScale(value % 100 == 0 ? 0 : 2, RoundingMode.UNNECESSARY).toPlainString();
    }
}
