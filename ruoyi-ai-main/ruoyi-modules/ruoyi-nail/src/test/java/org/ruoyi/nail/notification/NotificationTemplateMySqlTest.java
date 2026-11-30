package org.ruoyi.nail.notification;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.nail.notification.domain.NailNotificationTemplate;
import org.ruoyi.nail.notification.service.NotificationTemplateService;
import org.ruoyi.nail.payment.PaymentMySqlTestSupport;
import org.ruoyi.nail.shared.exception.NailBusinessException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 通知文案配置（V065）：启用模板优先，缺行/停用/删除都回退 {@code NotificationDispatcher} 的代码常量。
 *
 * <p>断言的重点是"配置化不改变既有行为"：没有任何模板时 V058 的通知期望（标题=代码常量、
 * 正文带订单号）必须逐字不变；只有显式建了启用模板，文案与业务类型才由 DB 决定。
 */
@Tag("dev")
@EnabledIfSystemProperty(named = "nail.test.mysql", matches = "true")
class NotificationTemplateMySqlTest extends PaymentMySqlTestSupport {

    @Test
    void enabledTemplateRendersPlaceholdersAndKeepsUnknownOnes() throws Exception {
        long orderId = createOrder("request-tpl-0001");
        payments.prepay(TENANT, CONSUMER, orderId, "pay-req-t0001");
        String orderNo = orderNo(orderId);
        notificationTemplates.create(TENANT, 7L, new NotificationTemplateService.Command("ORDER_PAID", "AFTERSALE",
            "订单 ${orderNo} 已支付", "订单 ${orderNo} 收款成功，事件 ${eventType}，未知 ${amountCents}",
            true, "首版文案"));

        assertEquals("PROCESSED", mockNotify(orderNo, 39800L, "NTF-TPL-0001"));
        dispatcher.dispatchDue();

        // 标题与正文都按模板渲染；${amountCents} 不在 payload 里（ORDER_PAID 只带 orderId），原样保留。
        assertEquals("订单 " + orderNo + " 已支付", titleOf("ORDER_PAID"));
        assertEquals("订单 " + orderNo + " 收款成功，事件 ORDER_PAID，未知 ${amountCents}", bodyOf("ORDER_PAID"));
        // bizType 由模板决定，而不是代码里的"仅售后走 AFTERSALE"分支。
        assertEquals("AFTERSALE", bizTypeOf("ORDER_PAID"));
        // 没有模板的事件继续走代码常量，正文保持"标题 + 订单号"的老格式。
        assertEquals("订单已创建", titleOf("ORDER_CREATED"));
        assertEquals("订单已创建，订单号 " + orderNo, bodyOf("ORDER_CREATED"));
    }

    @Test
    void disabledOrDeletedTemplateFallsBackToTheCodeConstant() throws Exception {
        long orderId = createOrder("request-tpl-0002");
        payments.prepay(TENANT, CONSUMER, orderId, "pay-req-t0002");
        String orderNo = orderNo(orderId);
        NailNotificationTemplate created = notificationTemplates.create(TENANT, 7L,
            new NotificationTemplateService.Command("ORDER_PAID", "ORDER", "自定义标题", "自定义正文", false, null));
        // 停用行与"没有行"等效：既不渲染，也不占用派发资格。
        assertNull(notificationTemplates.resolve(TENANT, "ORDER_PAID"));

        assertEquals("PROCESSED", mockNotify(orderNo, 39800L, "NTF-TPL-0002"));
        dispatcher.dispatchDue();
        assertEquals("订单支付成功", titleOf("ORDER_PAID"));
        assertEquals("订单支付成功，订单号 " + orderNo, bodyOf("ORDER_PAID"));

        // 删除后同样回退；删除命中 0 行时报错而不是静默成功。
        notificationTemplates.delete(TENANT, created.getId());
        assertTrue(notificationTemplates.list(TENANT, null, null, new PageQuery(50, 1)).getRows().isEmpty());
        NailBusinessException missing = assertThrows(NailBusinessException.class,
            () -> notificationTemplates.delete(TENANT, created.getId()));
        assertEquals("NAIL_NOTIFICATION_TEMPLATE_INVALID", missing.getErrorCode().getCode());
    }

    /**
     * 代码常量表里没有的事件类型（PAYMENT_SUCCEEDED）默认只被确认掉、不产生通知；
     * 运营建了启用模板后它才被派发——这是显式配置的结果，不是配置疏漏。
     */
    @Test
    void templateTurnsAnOtherwiseIgnoredEventTypeIntoANotification() throws Exception {
        long orderId = createOrder("request-tpl-0003");
        payments.prepay(TENANT, CONSUMER, orderId, "pay-req-t0003");
        assertEquals("PROCESSED", mockNotify(orderNo(orderId), 39800L, "NTF-TPL-0003"));
        dispatcher.dispatchDue();
        assertEquals(2, count("nail_notification"));
        assertEquals(0, countWhere("nail_notification", "template_code = 'PAYMENT_SUCCEEDED'"));
        assertEquals(3, countWhere("nail_outbox_event", "status = 'DISPATCHED'"));

        jdbc.update("UPDATE nail_outbox_event SET status = 'PENDING', next_attempt_time = NOW(3)");
        notificationTemplates.create(TENANT, 7L, new NotificationTemplateService.Command("PAYMENT_SUCCEEDED", "ORDER",
            "收款成功", "订单 ${orderNo} 已收款", true, null));
        dispatcher.dispatchDue();
        assertEquals("订单 " + orderNo(orderId) + " 已收款", bodyOf("PAYMENT_SUCCEEDED"));
        assertEquals(3, count("nail_notification"));
    }

    /** 正文里的 {@code $} 与反斜杠必须按字面处理：替换值若被当成正则反向引用会抛异常或吃掉字符。 */
    @Test
    void literalDollarAndBackslashInTemplateArePreserved() throws Exception {
        long orderId = createOrder("request-tpl-0004");
        payments.prepay(TENANT, CONSUMER, orderId, "pay-req-t0004");
        String orderNo = orderNo(orderId);
        notificationTemplates.create(TENANT, 7L, new NotificationTemplateService.Command("ORDER_PAID", "ORDER",
            "已收款 ${orderNo}", "实收 $100.50 或 \\ 转义符，订单 ${orderNo}", true, null));

        assertEquals("PROCESSED", mockNotify(orderNo, 39800L, "NTF-TPL-0004"));
        dispatcher.dispatchDue();
        assertEquals("实收 $100.50 或 \\ 转义符，订单 " + orderNo, bodyOf("ORDER_PAID"));
    }

    @Test
    void crudValidatesInputAdvancesVersionAndIsolatesTenants() {
        NailNotificationTemplate created = notificationTemplates.create(TENANT, 7L,
            new NotificationTemplateService.Command("ORDER_SHIPPED", "ORDER", "已发货", "订单 ${orderNo} 已发货", true,
                null));
        assertEquals(1, created.getVersion());
        assertEquals(1, created.getEnabled());
        assertEquals(7L, created.getCreateBy());

        NailNotificationTemplate updated = notificationTemplates.update(TENANT, 9L, created.getId(),
            new NotificationTemplateService.Command(null, null, "已发货（新）", null, false, "停用观察"));
        assertEquals(2, updated.getVersion());
        assertEquals("已发货（新）", updated.getTitle());
        // 未传的字段保持原值：正文与事件类型都不被清空。
        assertEquals("订单 ${orderNo} 已发货", updated.getBody());
        assertEquals("ORDER_SHIPPED", updated.getTemplateCode());
        assertEquals(0, updated.getEnabled());
        assertEquals(9L, updated.getUpdateBy());

        // 同租户同事件类型唯一；不同租户互不可见。
        NailBusinessException duplicate = assertThrows(NailBusinessException.class,
            () -> notificationTemplates.create(TENANT, 7L, new NotificationTemplateService.Command("ORDER_SHIPPED",
                "ORDER", "重复", "重复", true, null)));
        assertEquals("NAIL_NOTIFICATION_TEMPLATE_INVALID", duplicate.getErrorCode().getCode());
        assertNull(notificationTemplates.resolve("tenant-b", "ORDER_SHIPPED"));
        assertTrue(notificationTemplates.list("tenant-b", null, null, new PageQuery(50, 1)).getRows().isEmpty());
        assertEquals(1, notificationTemplates.list(TENANT, "SHIPPED", null, new PageQuery(50, 1)).getRows().size());
        assertEquals(1, notificationTemplates.list(TENANT, null, false, new PageQuery(50, 1)).getRows().size());
        assertTrue(notificationTemplates.list(TENANT, null, true, new PageQuery(50, 1)).getRows().isEmpty());

        // 输入校验：事件类型必须是大写编码，业务类型必须在白名单内，标题正文不能为空。
        assertEquals("NAIL_NOTIFICATION_TEMPLATE_INVALID", codeOf(() -> notificationTemplates.create(TENANT, 7L,
            new NotificationTemplateService.Command("order_shipped", "ORDER", "标题", "正文", true, null))));
        assertEquals("NAIL_NOTIFICATION_TEMPLATE_INVALID", codeOf(() -> notificationTemplates.create(TENANT, 7L,
            new NotificationTemplateService.Command("ORDER_CLOSED", "PAYMENT", "标题", "正文", true, null))));
        assertEquals("NAIL_NOTIFICATION_TEMPLATE_INVALID", codeOf(() -> notificationTemplates.create(TENANT, 7L,
            new NotificationTemplateService.Command("ORDER_CLOSED", "ORDER", "  ", "正文", true, null))));
        assertEquals("NAIL_NOTIFICATION_TEMPLATE_INVALID", codeOf(() -> notificationTemplates.update(TENANT, 7L,
            999_999L, new NotificationTemplateService.Command(null, null, "不存在", null, null, null))));
    }

    private String codeOf(Runnable action) {
        return assertThrows(NailBusinessException.class, action::run).getErrorCode().getCode();
    }

    private String titleOf(String templateCode) {
        return jdbc.queryForObject("SELECT title FROM nail_notification WHERE template_code = ?", String.class,
            templateCode);
    }

    private String bodyOf(String templateCode) {
        return jdbc.queryForObject("SELECT body FROM nail_notification WHERE template_code = ?", String.class,
            templateCode);
    }

    private String bizTypeOf(String templateCode) {
        return jdbc.queryForObject("SELECT biz_type FROM nail_notification WHERE template_code = ?", String.class,
            templateCode);
    }
}