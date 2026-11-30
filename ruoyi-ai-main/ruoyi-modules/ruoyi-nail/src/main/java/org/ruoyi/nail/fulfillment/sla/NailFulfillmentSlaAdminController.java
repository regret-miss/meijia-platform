package org.ruoyi.nail.fulfillment.sla;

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
 * 履约承诺配置（V065）。只影响之后支付成功的订单：已付款订单的承诺时间在支付时就被快照，
 * 改规则不会回头改写它们（订单级调整走 {@code /nail/orders/{id}/promised-ship-time} 的人工覆盖）。
 */
@RestController
@RequestMapping("/nail/fulfillment-sla")
@RequiredArgsConstructor
public class NailFulfillmentSlaAdminController {

    private final NailFulfillmentSlaService slas;
    private final NailOperatorProvider operators;

    @GetMapping
    @SaCheckPermission("nail:fulfillment-sla:list")
    public TableDataInfo<NailFulfillmentSla> list(PageQuery pageQuery) {
        return slas.list(TenantHelper.getTenantId(), pageQuery);
    }

    /** 当前生效承诺；data 为 null 表示该租户不承诺发货时间（订单不计入准时发货率分母）。 */
    @GetMapping("/effective")
    @SaCheckPermission("nail:fulfillment-sla:list")
    public R<NailFulfillmentSla> effective() {
        return R.ok(slas.effective(TenantHelper.getTenantId()));
    }

    @PostMapping
    @SaCheckPermission("nail:fulfillment-sla:create")
    @Log(title = "履约承诺", businessType = BusinessType.INSERT)
    @RepeatSubmit
    public R<NailFulfillmentSla> create(@Valid @RequestBody SlaBody body) {
        return R.ok(slas.create(TenantHelper.getTenantId(), operators.currentUserId(), body.toCommand()));
    }

    @PutMapping("/{slaId}")
    @SaCheckPermission("nail:fulfillment-sla:edit")
    @Log(title = "履约承诺", businessType = BusinessType.UPDATE)
    @RepeatSubmit
    public R<NailFulfillmentSla> update(@PathVariable long slaId, @Valid @RequestBody SlaBody body) {
        return R.ok(slas.update(TenantHelper.getTenantId(), operators.currentUserId(), slaId, body.toCommand()));
    }

    @DeleteMapping("/{slaId}")
    @SaCheckPermission("nail:fulfillment-sla:edit")
    @Log(title = "履约承诺", businessType = BusinessType.DELETE)
    public R<Void> delete(@PathVariable long slaId) {
        slas.delete(TenantHelper.getTenantId(), slaId);
        return R.ok();
    }

    public record SlaBody(Integer promiseDays, Boolean enabled, Date effectiveFrom, String remark) {
        NailFulfillmentSlaService.Command toCommand() {
            return new NailFulfillmentSlaService.Command(promiseDays, enabled, effectiveFrom, remark);
        }
    }
}