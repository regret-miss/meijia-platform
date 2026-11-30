package org.ruoyi.nail.aftersale.controller;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.nail.aftersale.rule.NailAfterSaleRule;
import org.ruoyi.nail.aftersale.rule.NailAfterSaleRuleMapper;
import org.ruoyi.nail.aftersale.rule.NailAfterSaleRuleService;
import org.ruoyi.nail.aftersale.service.AfterSaleEvidenceStorage;
import org.ruoyi.nail.aftersale.service.AfterSaleService;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;

import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * 消费者规则预览：只暴露买家必须知道的"窗口天数、是否需要举证"；自动通过金额阈值刻意不出现，
 * 否则消费者可以把金额压到阈值以内来绕过人工审核。字段裁剪是硬要求，所以这里直接断言记录的字段集合。
 */
@Tag("dev")
@ExtendWith(MockitoExtension.class)
class ConsumerAfterSaleRulePreviewTest {

    private static final String TENANT = "tenant-a";

    @Mock
    private NailAfterSaleRuleMapper rules;
    @Mock
    private AfterSaleService aftersales;
    @Mock
    private AfterSaleEvidenceStorage evidenceStorage;

    @Test
    void previewMirrorsTheWindowAndEvidenceFlagOfTheEffectiveRule() {
        when(rules.findEffective(TENANT)).thenReturn(rule(15, 1, 3_200L));

        NailAfterSaleRuleService.ConsumerRulePreview preview =
            new NailAfterSaleRuleService(rules).consumerPreview(TENANT);

        assertEquals(15, preview.applyWindowDays());
        assertTrue(preview.evidenceRequired());
    }

    /** 无生效行 = V1 兜底：窗口不限制、不要求举证，与申请闸门的判定一致。 */
    @Test
    void previewFallsBackToUnlimitedWindowWithoutAnEffectiveRule() {
        when(rules.findEffective(TENANT)).thenReturn(null);

        NailAfterSaleRuleService.ConsumerRulePreview preview =
            new NailAfterSaleRuleService(rules).consumerPreview(TENANT);

        assertEquals(0, preview.applyWindowDays());
        assertFalse(preview.evidenceRequired());
    }

    @Test
    void previewRecordExposesOnlyTheWindowAndTheEvidenceFlag() {
        List<String> components = Arrays.stream(
                NailAfterSaleRuleService.ConsumerRulePreview.class.getRecordComponents())
            .map(RecordComponent::getName)
            .toList();

        assertEquals(List.of("applyWindowDays", "evidenceRequired"), components);
        assertThrows(NoSuchFieldException.class, () -> NailAfterSaleRuleService.ConsumerRulePreview.class
            .getDeclaredField("autoApproveAmountCent"));
    }

    /** 端点只做转发：消费者拿到的就是裁剪后的视图（租户取自登录主体，不由客户端指定）。 */
    @Test
    void endpointReturnsTheTrimmedPreviewOfThePrincipalTenant() {
        when(rules.findEffective(TENANT)).thenReturn(rule(30, 0, 5_000L));
        ConsumerAfterSaleController controller = new ConsumerAfterSaleController(aftersales, evidenceStorage,
            new NailAfterSaleRuleService(rules));

        var response = controller.rulePreview(new ConsumerPrincipal(1L, TENANT, "site-a"));

        assertEquals(30, response.getData().applyWindowDays());
        assertFalse(response.getData().evidenceRequired());
    }

    private static NailAfterSaleRule rule(Integer windowDays, Integer evidenceRequired, Long threshold) {
        NailAfterSaleRule rule = new NailAfterSaleRule();
        rule.setTenantId(TENANT);
        rule.setRulesVersion("V3-PREVIEW");
        rule.setApplyWindowDays(windowDays);
        rule.setEvidenceRequired(evidenceRequired);
        rule.setMaxRefundRatioBp(10_000);
        rule.setAutoApproveAmountCent(threshold);
        rule.setEnabled(1);
        return rule;
    }
}