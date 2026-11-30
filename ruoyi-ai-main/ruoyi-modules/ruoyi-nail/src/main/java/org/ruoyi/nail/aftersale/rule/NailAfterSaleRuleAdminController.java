package org.ruoyi.nail.aftersale.rule;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.idempotent.annotation.RepeatSubmit;
import org.ruoyi.common.log.annotation.Log;
import org.ruoyi.common.log.enums.BusinessType;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Date;

/**
 * 售后规则配置（V065）。门控 {@code nail.trade}：规则 Mapper 由 {@code AfterSaleRuleConfiguration}
 * 在 trade 门控下注册，消费者入口是否开启不影响门店配置售后规则。
 */
@RestController
@RequestMapping("/nail/aftersale-rules")
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "nail.trade", name = "enabled", havingValue = "true", matchIfMissing = true)
public class NailAfterSaleRuleAdminController {

    private final NailAfterSaleRuleService rules;
    private final NailOperatorProvider operators;

    @GetMapping
    @SaCheckPermission("nail:aftersale-rule:list")
    public TableDataInfo<NailAfterSaleRule> list(PageQuery pageQuery) {
        return rules.list(TenantHelper.getTenantId(), pageQuery);
    }

    /** 当前生效规则；data 为 null 表示回退 V1（窗口与比例不限制）。 */
    @GetMapping("/effective")
    @SaCheckPermission("nail:aftersale-rule:list")
    public R<NailAfterSaleRule> effective() {
        return R.ok(rules.effective(TenantHelper.getTenantId()));
    }

    @PostMapping
    @SaCheckPermission("nail:aftersale-rule:create")
    @Log(title = "售后规则", businessType = BusinessType.INSERT)
    @RepeatSubmit
    public R<NailAfterSaleRule> create(@Valid @RequestBody RuleBody body) {
        return R.ok(rules.create(TenantHelper.getTenantId(), operators.currentUserId(), body.toCommand()));
    }

    @PutMapping("/{ruleId}")
    @SaCheckPermission("nail:aftersale-rule:edit")
    @Log(title = "售后规则", businessType = BusinessType.UPDATE)
    @RepeatSubmit
    public R<NailAfterSaleRule> update(@PathVariable long ruleId, @Valid @RequestBody RuleBody body) {
        return R.ok(rules.update(TenantHelper.getTenantId(), operators.currentUserId(), ruleId, body.toCommand()));
    }

    @DeleteMapping("/{ruleId}")
    @SaCheckPermission("nail:aftersale-rule:remove")
    @Log(title = "售后规则", businessType = BusinessType.DELETE)
    public R<Void> delete(@PathVariable long ruleId) {
        rules.delete(TenantHelper.getTenantId(), ruleId);
        return R.ok();
    }

    /** 全部字段可空：创建时版本号必填（服务层校验），修改时未传即保持原值。 */
    public record RuleBody(String rulesVersion, Integer applyWindowDays, Boolean evidenceRequired,
        Integer maxRefundRatioBp, Long autoApproveAmountCent, Boolean enabled, Date effectiveFrom, String remark) {
        NailAfterSaleRuleService.Command toCommand() {
            return new NailAfterSaleRuleService.Command(rulesVersion, applyWindowDays, evidenceRequired,
                maxRefundRatioBp, autoApproveAmountCent, enabled, effectiveFrom, remark);
        }
    }
}