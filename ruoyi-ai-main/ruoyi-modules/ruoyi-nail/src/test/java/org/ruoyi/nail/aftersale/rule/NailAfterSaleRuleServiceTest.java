package org.ruoyi.nail.aftersale.rule;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;

import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 售后规则列表：分页参数与租户过滤原样透传，total 回给前端，不再有硬编码条数上限。 */
@Tag("dev")
@ExtendWith(MockitoExtension.class)
class NailAfterSaleRuleServiceTest {

    @Mock
    private NailAfterSaleRuleMapper rules;

    @Test
    void listPassesPageAndTenantAndReturnsTotal() {
        AtomicReference<Page<NailAfterSaleRule>> sent = new AtomicReference<>();
        when(rules.selectPage(any(), eq("tenant-a"))).thenAnswer(invocation -> {
            Page<NailAfterSaleRule> page = invocation.getArgument(0);
            sent.set(page);
            page.setRecords(List.of(rule(11L)));
            page.setTotal(7L);
            return page;
        });

        TableDataInfo<NailAfterSaleRule> result = new NailAfterSaleRuleService(rules)
            .list("tenant-a", new PageQuery(20, 3));

        assertEquals(3, sent.get().getCurrent());
        assertEquals(20, sent.get().getSize());
        assertEquals(7L, result.getTotal());
        assertEquals(1, result.getRows().size());
        assertEquals(11L, result.getRows().get(0).getId());
        verify(rules).selectPage(any(), eq("tenant-a"));
    }

    /** 上限由前端传的 pageSize 决定：500 条不会被截断成 200。 */
    @Test
    void listDoesNotClampThePageSize() {
        AtomicReference<Page<NailAfterSaleRule>> sent = new AtomicReference<>();
        when(rules.selectPage(any(), eq("tenant-a"))).thenAnswer(invocation -> {
            Page<NailAfterSaleRule> page = invocation.getArgument(0);
            sent.set(page);
            return page;
        });

        new NailAfterSaleRuleService(rules).list("tenant-a", new PageQuery(500, 1));

        assertEquals(500, sent.get().getSize());
    }

    /** 缺省 pageSize 时回落到改造前的默认 50，不会退化成 PageQuery 默认的"查全部"。 */
    @Test
    void listUsesLegacyDefaultSizeWhenPageSizeOmitted() {
        AtomicReference<Page<NailAfterSaleRule>> sent = new AtomicReference<>();
        when(rules.selectPage(any(), eq("tenant-a"))).thenAnswer(invocation -> {
            Page<NailAfterSaleRule> page = invocation.getArgument(0);
            sent.set(page);
            return page;
        });

        new NailAfterSaleRuleService(rules).list("tenant-a", new PageQuery(null, 1));

        assertEquals(50, sent.get().getSize());
    }

    /**
     * update 省略开关时必须保持原值：null 分支直接回填既有值，不能再落到任何 fallback 上
     * （这里曾有一个恒不生效、且默认值与 create 相反的 true 分支）。
     */
    @Test
    void updateKeepsStoredValuesWhenTheCommandOmitsThem() {
        NailAfterSaleRule existing = rule(11L);
        existing.setApplyWindowDays(20);
        existing.setEvidenceRequired(1);
        existing.setMaxRefundRatioBp(5000);
        existing.setAutoApproveAmountCent(300L);
        existing.setEnabled(0);
        existing.setEffectiveFrom(new Date(1_700_000_000_000L));
        existing.setRemark("旧备注");
        when(rules.find("tenant-a", 11L)).thenReturn(existing);
        ArgumentCaptor<NailAfterSaleRule> sent = ArgumentCaptor.forClass(NailAfterSaleRule.class);

        new NailAfterSaleRuleService(rules).update("tenant-a", 7L, 11L,
            new NailAfterSaleRuleService.Command(null, null, null, null, null, null, null, null));

        verify(rules).updateContent(eq("tenant-a"), sent.capture());
        NailAfterSaleRule changed = sent.getValue();
        // 落库的是完整行：省略的字段回填既有值，而不是 create 的默认值（evidenceRequired=false）。
        assertEquals(1, changed.getEvidenceRequired().intValue());
        assertEquals(0, changed.getEnabled().intValue());
        assertEquals(20, changed.getApplyWindowDays().intValue());
        assertEquals(5000, changed.getMaxRefundRatioBp().intValue());
        assertEquals(300L, changed.getAutoApproveAmountCent().longValue());
        assertEquals(existing.getEffectiveFrom(), changed.getEffectiveFrom());
        assertEquals("旧备注", changed.getRemark());
        assertEquals(7L, changed.getUpdateBy().longValue());
    }

    private static NailAfterSaleRule rule(long id) {
        NailAfterSaleRule rule = new NailAfterSaleRule();
        rule.setId(id);
        rule.setTenantId("tenant-a");
        rule.setRulesVersion("V2");
        return rule;
    }
}