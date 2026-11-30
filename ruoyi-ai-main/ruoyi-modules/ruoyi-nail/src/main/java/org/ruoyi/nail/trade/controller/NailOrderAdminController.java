package org.ruoyi.nail.trade.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.idempotent.annotation.RepeatSubmit;
import org.ruoyi.common.log.annotation.Log;
import org.ruoyi.common.log.enums.BusinessType;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.ruoyi.nail.trade.domain.NailOrder;
import org.ruoyi.nail.trade.domain.NailOrderTransition;
import org.ruoyi.nail.trade.service.NailOrderStateService;
import org.ruoyi.nail.trade.service.OrderService;
import org.springframework.web.bind.annotation.*;

import java.util.Date;
import java.util.List;

/** Admin order queries; state mutations belong to the domain that owns each workflow step. */
@RestController
@RequestMapping("/nail/orders")
@RequiredArgsConstructor
public class NailOrderAdminController {

    private final OrderService orders;
    private final NailOrderStateService states;
    private final NailOperatorProvider operators;

    /**
     * 管理端订单列表。{@code status} 为空时查询全部订单（含已支付/待支付/已完成/已取消），按最新下单倒序；
     * {@code overdueUnshipped=true} 时只看"逾期未发货"（已收款、未发货、承诺发货时点已过，口径与看板待办块一致），
     * 两个条件可组合使用（AND）。
     */
    @GetMapping
    @SaCheckPermission("nail:order:list")
    public TableDataInfo<NailOrder> list(@RequestParam(required = false) String status,
        @RequestParam(defaultValue = "false") boolean overdueUnshipped, PageQuery pageQuery) {
        return orders.listOrders(TenantHelper.getTenantId(), status, overdueUnshipped, pageQuery);
    }

    @GetMapping("/{orderId}")
    @SaCheckPermission("nail:order:query")
    public R<OrderService.OrderView> detail(@PathVariable long orderId) {
        return R.ok(orders.view(TenantHelper.getTenantId(), orderId));
    }

    @GetMapping("/{orderId}/timeline")
    @SaCheckPermission("nail:order:query")
    public R<List<NailOrderTransition>> timeline(@PathVariable long orderId) {
        return R.ok(orders.timeline(TenantHelper.getTenantId(), orderId));
    }

    /**
     * 人工覆盖承诺发货时间。承诺时间只在支付成功时自动快照，事后调整必须走这里：
     * 原因是必填项，并会作为订单操作审计落库（操作码 PROMISE_SHIP_OVERRIDE）。
     */
    @PostMapping("/{orderId}/promised-ship-time")
    @SaCheckPermission("nail:order:promise-override")
    @Log(title = "订单承诺发货时间", businessType = BusinessType.UPDATE)
    @RepeatSubmit
    public R<NailOrder> overridePromisedShipTime(@PathVariable long orderId,
        @RequestHeader("X-Request-Id") String requestId, @Valid @RequestBody PromiseOverrideBody body) {
        return R.ok(states.overridePromisedShipTime(TenantHelper.getTenantId(), orderId, body.promisedShipTime(),
            body.reason(), requestId, operators.currentUserId()));
    }

    public record PromiseOverrideBody(@NotNull Date promisedShipTime, @NotBlank String reason) {}
}
