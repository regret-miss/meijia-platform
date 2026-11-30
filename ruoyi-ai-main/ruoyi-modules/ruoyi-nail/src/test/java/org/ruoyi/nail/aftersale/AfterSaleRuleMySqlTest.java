package org.ruoyi.nail.aftersale;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.nail.aftersale.domain.NailAfterSale;
import org.ruoyi.nail.aftersale.rule.NailAfterSaleRule;
import org.ruoyi.nail.aftersale.rule.NailAfterSaleRuleService;
import org.ruoyi.nail.aftersale.service.AfterSaleService;
import org.ruoyi.nail.shared.exception.NailBusinessException;

import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 售后规则配置（V065）：窗口与期望金额比例上限参与校验，版本号冻结到售后单上；
 * 没有生效规则时回退 V1——也就是本特性落地前的硬编码行为（申请窗口与比例都不限制）。
 *
 * <p>本类的规则都打开了举证要求，所以申请必须带一件证据（{@link #proof()}）；窗口/比例拒绝发生在
 * 举证校验之前，因此这两个用例不带证据也能拿到各自的错误码。
 */
@Tag("dev")
@EnabledIfSystemProperty(named = "nail.test.mysql", matches = "true")
class AfterSaleRuleMySqlTest extends AftersaleMySqlTestSupport {

    private static final long LINE = 19900L;

    /** 规则切换只影响新申请：老单已冻结的版本号不会被追改。 */
    @Test
    void effectiveRuleFreezesItsVersionAndReplacesTheOlderOne() throws Exception {
        long orderId = paidOrder("request-rule-0001", "pay-rule-0001", "NTF-RULE-0001");
        markReceived(orderId, "ship-rule-0001", "receive-rule-0001");
        aftersaleRules.create(TENANT, 7L, new NailAfterSaleRuleService.Command("V2-15D", 15, true, 10000, 0L, true,
            null, "首版规则"));
        assertEquals("V2-15D", aftersaleRules.effective(TENANT).getRulesVersion());

        NailAfterSale case1 = aftersales.apply(TENANT, CONSUMER, orderId, "PART_REFUND", "断裂了一只",
            List.of(new AfterSaleService.ApplyItem(firstOrderItemId(orderId), 1, LINE)), proof(), "as-rule-0001");
        assertEquals("V2-15D", case1.getRulesVersion());

        // 更晚生效的规则接管；先申请的售后单仍保留 V2-15D。
        p2(TENANT, "V2-30D", 30);
        assertEquals("V2-30D", aftersaleRules.effective(TENANT).getRulesVersion());
        assertEquals("V2-15D", jdbc.queryForObject("SELECT rules_version FROM nail_after_sale WHERE id = ?",
            String.class, case1.getId()));
        assertEquals(2, aftersaleRules.list(TENANT, new PageQuery(50, 1)).getRows().size());
    }

    @Test
    void windowIsCountedFromTheFirstSuccessfulPayment() throws Exception {
        long orderId = paidOrder("request-rule-0002", "pay-rule-0002", "NTF-RULE-0002");
        markReceived(orderId, "ship-rule-0002", "receive-rule-0002");
        aftersaleRules.create(TENANT, 7L, new NailAfterSaleRuleService.Command("V2-15D", 15, true, 10000, 0L, true,
            null, null));
        jdbc.update("UPDATE nail_payment_transaction SET paid_time = DATE_SUB(NOW(3), INTERVAL 20 DAY) WHERE order_id = ?",
            orderId);

        NailBusinessException expired = assertThrows(NailBusinessException.class, () -> aftersales.apply(TENANT,
            CONSUMER, orderId, "PART_REFUND", "断裂了一只",
            List.of(new AfterSaleService.ApplyItem(firstOrderItemId(orderId), 1, LINE)), "as-rule-0002"));
        assertEquals("NAIL_AFTERSALE_WINDOW_EXPIRED", expired.getErrorCode().getCode());
        // 窗口不通过时不留下任何痕迹：售后单与订单售后维度都没动。
        assertEquals(0, count("nail_after_sale"));
        assertEquals("NONE", orderField(orderId, "after_sale_status"));

        // 放宽窗口后同一订单可以正常申请。
        p2(TENANT, "V2-30D", 30);
        assertEquals("V2-30D", aftersales.apply(TENANT, CONSUMER, orderId, "PART_REFUND", "断裂了一只",
            List.of(new AfterSaleService.ApplyItem(firstOrderItemId(orderId), 1, LINE)), proof(), "as-rule-0002b")
            .getRulesVersion());
    }

    /** 比例上限用整数比较：恰好等于上限放行，超过一分钱都拒绝。 */
    @Test
    void refundRatioCapUsesTheOrderTotalAsDenominator() throws Exception {
        long orderId = paidOrder("request-rule-0003", "pay-rule-0003", "NTF-RULE-0003");
        markReceived(orderId, "ship-rule-0003", "receive-rule-0003");
        aftersaleRules.create(TENANT, 7L, new NailAfterSaleRuleService.Command("V2-HALF", 30, true, 5000, 0L, true,
            null, null));
        long orderItemId = firstOrderItemId(orderId);

        NailBusinessException exceeds = assertThrows(NailBusinessException.class, () -> aftersales.apply(TENANT,
            CONSUMER, orderId, "PART_REFUND", "整单都要退",
            List.of(new AfterSaleService.ApplyItem(orderItemId, 1, TOTAL / 2 + 1)), "as-rule-0003"));
        assertEquals("NAIL_AFTERSALE_AMOUNT_EXCEEDS_LIMIT", exceeds.getErrorCode().getCode());
        assertEquals(0, count("nail_after_sale"));

        // 恰好 50%（39800 × 5000/10000 = 19900）不算超过。
        assertEquals("V2-HALF", aftersales.apply(TENANT, CONSUMER, orderId, "PART_REFUND", "半数退款",
            List.of(new AfterSaleService.ApplyItem(orderItemId, 1, TOTAL / 2)), proof(), "as-rule-0003b")
            .getRulesVersion());
    }

    /** 未启用、未到生效时间、以及别的租户的规则都不生效：一律回退 V1。 */
    @Test
    void disabledFutureAndForeignRulesDoNotApply() throws Exception {
        long orderId = paidOrder("request-rule-0004", "pay-rule-0004", "NTF-RULE-0004");
        markReceived(orderId, "ship-rule-0004", "receive-rule-0004");
        aftersaleRules.create(TENANT, 7L, new NailAfterSaleRuleService.Command("V2-OFF", 0, true, 10000, 0L, false,
            null, "停用"));
        aftersaleRules.create(TENANT, 7L, new NailAfterSaleRuleService.Command("V2-FUTURE", 0, true, 10000, 0L, true,
            new Date(System.currentTimeMillis() + 3_600_000L), "未生效"));
        assertNull(aftersaleRules.effective(TENANT));
        assertNull(aftersaleRules.effective("tenant-b"));

        // V1 兜底：全额退款（39800）在没有任何生效规则时必须放行。
        assertEquals("V1", aftersales.apply(TENANT, CONSUMER, orderId, "FULL_REFUND", "整单不满意", List.of(),
            "as-rule-0004").getRulesVersion());
        assertEquals(2, aftersaleRules.list(TENANT, new PageQuery(50, 1)).getRows().size());
    }

    @Test
    void crudValidatesInputAndKeepsTheFrozenVersionImmutable() {
        NailAfterSaleRule created = aftersaleRules.create(TENANT, 7L, new NailAfterSaleRuleService.Command("V3", null,
            null, null, null, null, null, null));
        assertEquals(15, created.getApplyWindowDays().intValue());
        assertEquals(0, created.getEvidenceRequired().intValue());
        assertEquals(10000, created.getMaxRefundRatioBp().intValue());
        assertEquals(0L, created.getAutoApproveAmountCent());
        assertEquals(1, created.getEnabled().intValue());
        assertEquals(7L, created.getCreateBy());
        assertEquals("V3", aftersaleRules.effective(TENANT).getRulesVersion());

        // 版本号不可改：历史售后单已经冻结了这个字符串。
        assertEquals("NAIL_AFTERSALE_RULE_INVALID", codeOf(() -> aftersaleRules.update(TENANT, 9L, created.getId(),
            new NailAfterSaleRuleService.Command("V4", 10, null, null, null, null, null, null))));
        NailAfterSaleRule updated = aftersaleRules.update(TENANT, 9L, created.getId(),
            new NailAfterSaleRuleService.Command(null, 7, false, 3000, 500L, false, null, "收紧"));
        assertEquals("V3", updated.getRulesVersion());
        assertEquals(7, updated.getApplyWindowDays().intValue());
        assertEquals(0, updated.getEvidenceRequired().intValue());
        assertEquals(3000, updated.getMaxRefundRatioBp().intValue());
        assertEquals(500L, updated.getAutoApproveAmountCent());
        assertEquals(0, updated.getEnabled().intValue());
        assertEquals(9L, updated.getUpdateBy());
        assertNull(aftersaleRules.effective(TENANT));

        // 同租户版本号唯一；跨租户互不可见。
        assertEquals("NAIL_AFTERSALE_RULE_INVALID", codeOf(() -> aftersaleRules.create(TENANT, 7L,
            new NailAfterSaleRuleService.Command("V3", 15, null, null, null, null, null, null))));
        assertEquals("NAIL_AFTERSALE_RULE_INVALID", codeOf(() -> aftersaleRules.create(TENANT, 7L,
            new NailAfterSaleRuleService.Command("bad version", 15, null, null, null, null, null, null))));
        assertEquals("NAIL_AFTERSALE_RULE_INVALID", codeOf(() -> aftersaleRules.create(TENANT, 7L,
            new NailAfterSaleRuleService.Command("V5", 366, null, null, null, null, null, null))));
        assertEquals("NAIL_AFTERSALE_RULE_INVALID", codeOf(() -> aftersaleRules.create(TENANT, 7L,
            new NailAfterSaleRuleService.Command("V5", 15, null, 10001, null, null, null, null))));
        assertEquals("NAIL_AFTERSALE_RULE_INVALID", codeOf(() -> aftersaleRules.create(TENANT, 7L,
            new NailAfterSaleRuleService.Command("V5", 15, null, null, -1L, null, null, null))));
        assertEquals("NAIL_AFTERSALE_RULE_NOT_FOUND", codeOf(() -> aftersaleRules.update(TENANT, 7L, 999_999L,
            new NailAfterSaleRuleService.Command(null, 15, null, null, null, null, null, null))));
        assertEquals("NAIL_AFTERSALE_RULE_NOT_FOUND", codeOf(() -> aftersaleRules.delete(TENANT, 999_999L)));

        aftersaleRules.delete(TENANT, created.getId());
        assertEquals(0, aftersaleRules.list(TENANT, new PageQuery(50, 1)).getRows().size());
    }

    private String codeOf(Runnable action) {
        return assertThrows(NailBusinessException.class, action::run).getErrorCode().getCode();
    }

    /** 一件形态合法的举证：fileKey 与 mediaType 的格式校验与 POST /{afterSaleId}/evidence 同口径。 */
    private static List<AfterSaleService.ApplyEvidence> proof() {
        return List.of(new AfterSaleService.ApplyEvidence("nail/aftersale/tenant-a/20260101/proof.jpg", "image/jpeg"));
    }

    /**
     * 追加一条更晚生效的规则。生效时间交给数据库 NOW(3)（与生产一致），
     * "取最新一行"由 {@code effective_from DESC, id DESC} 决定，所以同秒创建也不会串位。
     */
    private void p2(String tenantId, String version, int windowDays) {
        aftersaleRules.create(tenantId, 7L, new NailAfterSaleRuleService.Command(version, windowDays, true, 10000, 0L,
            true, null, null));
    }
}