package org.ruoyi.nail.aftersale.rule;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.nail.shared.exception.NailBusinessException;

import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * 申请闸门里两条"首版落库不生效"的规则真正生效后的边界：无生效行时一律关闭（不要求举证、不自动通过），
 * 打开举证要求后申请必须带至少一件证据，自动通过阈值只是原样透出给调用方——闸门本身不动钱。
 */
@Tag("dev")
@ExtendWith(MockitoExtension.class)
class NailAfterSaleRuleGateTest {

    private static final String TENANT = "tenant-a";
    private static final long TOTAL = 39_800L;

    @Mock
    private NailAfterSaleRuleMapper rules;

    /** 要求举证但申请没带证据：按既有输入类错误码 422 拒绝，不新增异常体系。 */
    @Test
    void missingEvidenceIsRejectedWhenTheRuleRequiresIt() {
        when(rules.findEffective(TENANT)).thenReturn(rule("V2-EVIDENCE", 15, 1, 0L));

        NailBusinessException rejected = assertThrows(NailBusinessException.class,
            () -> new NailAfterSaleRuleService(rules).gate(TENANT, new Date(), 19_900L, TOTAL, 0));

        assertEquals("NAIL_AFTERSALE_INPUT_INVALID", rejected.getErrorCode().getCode());
        assertTrue(rejected.getMessage().contains("证据"), "拒绝原因要说清缺的是证据");
        assertTrue(rejected.getMessage().contains("V2-EVIDENCE"), "拒绝原因要带规则版本，便于运营对号");
    }

    @Test
    void onePieceOfEvidenceSatisfiesTheRequirement() {
        when(rules.findEffective(TENANT)).thenReturn(rule("V2-EVIDENCE", 15, 1, 0L));

        NailAfterSaleRuleService.Gate gate = new NailAfterSaleRuleService(rules)
            .gate(TENANT, new Date(), 19_900L, TOTAL, 1);

        assertEquals("V2-EVIDENCE", gate.rulesVersion());
    }

    /** 默认关闭：规则行显式写 0 与完全没有生效行都不拦申请。 */
    @Test
    void evidenceIsNotRequiredWhenTheFlagIsOffOrNoRuleIsEffective() {
        when(rules.findEffective(TENANT)).thenReturn(rule("V2-NO-EVIDENCE", 15, 0, 0L));
        assertEquals("V2-NO-EVIDENCE",
            new NailAfterSaleRuleService(rules).gate(TENANT, new Date(), 19_900L, TOTAL, 0).rulesVersion());

        when(rules.findEffective("tenant-b")).thenReturn(null);
        NailAfterSaleRuleService.Gate fallback = new NailAfterSaleRuleService(rules)
            .gate("tenant-b", new Date(), TOTAL, TOTAL, 0);
        assertEquals(NailAfterSaleRuleService.FALLBACK_RULES_VERSION, fallback.rulesVersion());
        assertEquals(0L, fallback.autoApproveAmountCent(), "无生效行 = 不自动通过");
    }

    /** 窗口拒绝发生在举证校验之前：既有错误码与语义不被新规则打乱。 */
    @Test
    void windowRejectionKeepsItsCodeEvenWithoutEvidence() {
        when(rules.findEffective(TENANT)).thenReturn(rule("V2-WINDOW", 15, 1, 0L));
        Date paidLongAgo = new Date(System.currentTimeMillis() - 20L * 86_400_000L);

        NailBusinessException expired = assertThrows(NailBusinessException.class,
            () -> new NailAfterSaleRuleService(rules).gate(TENANT, paidLongAgo, 19_900L, TOTAL, 0));

        assertEquals("NAIL_AFTERSALE_WINDOW_EXPIRED", expired.getErrorCode().getCode());
    }

    @Test
    void gateCarriesTheAutoApproveThreshold() {
        when(rules.findEffective(TENANT)).thenReturn(rule("V2-AUTO", 15, 0, 3_200L));

        assertEquals(3_200L, new NailAfterSaleRuleService(rules)
            .gate(TENANT, new Date(), 3_200L, TOTAL, 0).autoApproveAmountCent());
    }

    private static NailAfterSaleRule rule(String version, Integer windowDays, Integer evidenceRequired, Long threshold) {
        NailAfterSaleRule rule = new NailAfterSaleRule();
        rule.setTenantId(TENANT);
        rule.setRulesVersion(version);
        rule.setApplyWindowDays(windowDays);
        rule.setEvidenceRequired(evidenceRequired);
        rule.setMaxRefundRatioBp(10_000);
        rule.setAutoApproveAmountCent(threshold);
        rule.setEnabled(1);
        return rule;
    }
}