package org.ruoyi.nail.fulfillment.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.fulfillment.domain.NailLogisticsEvent;
import org.ruoyi.nail.fulfillment.domain.NailProductionTask;
import org.ruoyi.nail.fulfillment.domain.NailShipment;
import org.ruoyi.nail.fulfillment.service.FulfillmentService;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Date;
import java.util.List;

/**
 * Production, quality and logistics endpoints. Artisan actions (start production, submit for
 * inspection) verify the acting admin maps to the task's artisan; inspector/operator actions
 * require an admin session only.
 */
@RestController
@RequestMapping("/nail/fulfillment")
@RequiredArgsConstructor
public class NailFulfillmentAdminController {

    private final FulfillmentService fulfillment;
    private final NailOperatorProvider operators;

    public record InspectionInput(List<FulfillmentService.InspectionItem> items) {}
    public record ShipInput(String carrierCode, String trackingNo) {}
    public record LogisticsEventInput(String carrierCode, String trackingNo, String eventTime, String status,
        String description, String eventHash) {}

    @PostMapping("/assignments/{assignmentId}/start")
    @SaCheckPermission("nail:fulfillment:produce")
    public R<NailProductionTask> start(@PathVariable long assignmentId,
        @RequestHeader("X-Request-Id") String requestId) {
        return R.ok(fulfillment.startProduction(TenantHelper.getTenantId(), assignmentId, requestId,
            operators.currentUserId()));
    }

    @PostMapping("/tasks/{taskId}/submit-inspection")
    @SaCheckPermission("nail:fulfillment:produce")
    public R<NailProductionTask> submitInspection(@PathVariable long taskId,
        @RequestHeader("X-Request-Id") String requestId) {
        return R.ok(fulfillment.submitForInspection(TenantHelper.getTenantId(), taskId, requestId,
            operators.currentUserId()));
    }

    @PostMapping("/tasks/{taskId}/inspections")
    @SaCheckPermission("nail:fulfillment:inspect")
    public R<FulfillmentService.InspectionView> inspect(@PathVariable long taskId, @RequestBody InspectionInput input,
        @RequestHeader("X-Request-Id") String requestId) {
        return R.ok(fulfillment.recordInspection(TenantHelper.getTenantId(), taskId, input.items(), requestId,
            operators.currentUserId()));
    }

    @PostMapping("/orders/{orderId}/ship")
    @SaCheckPermission("nail:fulfillment:ship")
    public R<NailShipment> ship(@PathVariable long orderId, @RequestBody ShipInput input,
        @RequestHeader("X-Request-Id") String requestId) {
        return R.ok(fulfillment.ship(TenantHelper.getTenantId(), orderId, input.carrierCode(), input.trackingNo(),
            requestId, operators.currentUserId()));
    }

    @PostMapping("/logistics/events")
    @SaCheckPermission("nail:fulfillment:ship")
    public R<NailShipment> logisticsEvent(@RequestBody LogisticsEventInput input,
        @RequestHeader("X-Request-Id") String requestId) {
        return R.ok(fulfillment.recordLogisticsEvent(TenantHelper.getTenantId(), input.carrierCode(),
            input.trackingNo(), parseEventTime(input.eventTime()), input.status(), input.description(),
            input.eventHash(), requestId));
    }

    @PostMapping("/orders/{orderId}/confirm-receive")
    @SaCheckPermission("nail:fulfillment:ship")
    public R<NailShipment> confirmReceive(@PathVariable long orderId,
        @RequestHeader("X-Request-Id") String requestId) {
        return R.ok(fulfillment.confirmReceive(TenantHelper.getTenantId(), orderId, requestId));
    }

    @GetMapping("/tasks/{taskId}")
    @SaCheckPermission("nail:fulfillment:list")
    public R<FulfillmentService.TaskView> task(@PathVariable long taskId) {
        return R.ok(fulfillment.taskView(TenantHelper.getTenantId(), taskId));
    }

    @GetMapping("/tasks")
    @SaCheckPermission("nail:fulfillment:list")
    public TableDataInfo<NailProductionTask> tasks(@RequestParam(required = false) String status,
        PageQuery pageQuery) {
        return fulfillment.listTasks(TenantHelper.getTenantId(), status, pageQuery);
    }

    /** 物流轨迹时间线：运单的追加式事件流（含重复事件的去重结果），供履约页展示。 */
    @GetMapping("/shipments/{shipmentId}/events")
    @SaCheckPermission("nail:fulfillment:list")
    public R<List<NailLogisticsEvent>> shipmentEvents(@PathVariable long shipmentId) {
        return R.ok(fulfillment.listEvents(TenantHelper.getTenantId(), shipmentId));
    }

    private Date parseEventTime(String eventTime) {
        try {
            return Date.from(Instant.parse(eventTime));
        } catch (DateTimeParseException | NullPointerException invalid) {
            throw new NailBusinessException(NailErrorCode.FULFILLMENT_LOGISTICS_INVALID);
        }
    }
}
