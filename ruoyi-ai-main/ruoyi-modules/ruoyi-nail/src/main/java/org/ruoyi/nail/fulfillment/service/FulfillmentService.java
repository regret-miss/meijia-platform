package org.ruoyi.nail.fulfillment.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.artisan.domain.NailArtisan;
import org.ruoyi.nail.artisan.domain.NailOrderAssignment;
import org.ruoyi.nail.artisan.mapper.NailArtisanMapper;
import org.ruoyi.nail.artisan.mapper.NailAssignmentMapper;
import org.ruoyi.nail.fulfillment.config.FulfillmentProperties;
import org.ruoyi.nail.fulfillment.domain.NailLogisticsEvent;
import org.ruoyi.nail.fulfillment.domain.NailProductionProgress;
import org.ruoyi.nail.fulfillment.domain.NailProductionTask;
import org.ruoyi.nail.fulfillment.domain.NailQualityInspection;
import org.ruoyi.nail.fulfillment.domain.NailQualityItem;
import org.ruoyi.nail.fulfillment.domain.NailShipment;
import org.ruoyi.nail.fulfillment.mapper.NailFulfillmentMapper;
import org.ruoyi.nail.fulfillment.mapper.NailShipmentMapper;
import org.ruoyi.nail.notification.service.OutboxWriter;
import org.ruoyi.nail.shared.NailPageQueries;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.trade.service.NailOrderStateService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Production/quality/logistics workflow. Task and shipment rows move only with a matching order
 * fulfillment CAS via NailOrderStateService; the QC gate is enforced by requiring a PASS
 * inspection on the order's current task round before shipping.
 */
@Slf4j
@Service
public class FulfillmentService {

    private static final Set<String> ITEM_RESULTS = Set.of("PASS", "FAIL", "NA");
    /** 生产任务列表改造前的默认条数：pageSize 缺省时回落，避免 PageQuery 默认的"查全部"。 */
    private static final int DEFAULT_PAGE_SIZE = 50;

    public record InspectionItem(String itemCode, String result, String note) {}
    public record InspectionView(NailQualityInspection inspection, List<NailQualityItem> items) {}
    public record TaskView(NailProductionTask task, List<NailProductionProgress> progress,
        List<InspectionView> inspections) {}

    /**
     * Consumer projections. They deliberately omit artisan/assignment/operator/inspector ids,
     * shipment request ids, logistics event hashes, progress image object keys, inspection
     * template versions and failure reasons: none of those belong to the buyer.
     */
    public record LogisticsNodeView(Date eventTime, String status, String description) {}

    public record ConsumerShipmentView(String carrierCode, String trackingNo, String status,
        Date shippedTime, Date deliveredTime, Date autoConfirmDeadline, List<LogisticsNodeView> events) {}

    public record ConsumerProgressView(String node, String note, Date createTime) {}

    public record ConsumerInspectionView(Integer round, String result, Date createTime) {}

    public record ConsumerProductionView(Integer round, String status, Date startedTime, Date readyTime,
        Date createTime, List<ConsumerProgressView> progress, List<ConsumerInspectionView> inspections) {}

    /** Admin task list for the fulfillment console; details still go through {@link #taskView}. */
    public TableDataInfo<NailProductionTask> listTasks(String tenantId, String status, PageQuery pageQuery) {
        Page<NailProductionTask> page = tasks.selectPageTasks(
            NailPageQueries.withDefaultSize(pageQuery, DEFAULT_PAGE_SIZE).build(), tenantId, status);
        return TableDataInfo.build(page);
    }

    /** Append-only logistics timeline of one shipment; unknown ids are a 404, not an empty list. */
    public List<NailLogisticsEvent> listEvents(String tenantId, Long shipmentId) {
        NailShipment shipment = shipments.find(tenantId, shipmentId);
        if (shipment == null) {
            throw new NailBusinessException(NailErrorCode.FULFILLMENT_LOGISTICS_INVALID);
        }
        return shipments.listEvents(tenantId, shipmentId);
    }

    /**
     * Buyer-facing shipment timeline. Returns null before dispatch so the caller renders an empty
     * state rather than treating "not shipped yet" as an error. The caller must already have
     * verified that the order belongs to the requesting consumer.
     */
    public ConsumerShipmentView consumerShipment(String tenantId, Long orderId) {
        NailShipment shipment = shipments.findByOrder(tenantId, orderId);
        if (shipment == null) {
            return null;
        }
        List<LogisticsNodeView> events = shipments.listEvents(tenantId, shipment.getId()).stream()
            .map(event -> new LogisticsNodeView(event.getEventTime(), event.getStatus(), event.getDescription()))
            .toList();
        return new ConsumerShipmentView(shipment.getCarrierCode(), shipment.getTrackingNo(), shipment.getStatus(),
            shipment.getShippedTime(), shipment.getDeliveredTime(), shipment.getAutoConfirmDeadline(), events);
    }

    /**
     * Buyer-facing production progress of the order's LATEST round. {@code inspections} therefore
     * only carries the current round's result — earlier failed rounds stay in
     * {@code nail_quality_inspection} (rework never overwrites history) and remain visible to the
     * buyer through the order transition timeline, not here.
     *
     * <p>Returns null before an artisan starts production. Caller must have verified order ownership.
     */
    public ConsumerProductionView consumerProduction(String tenantId, Long orderId) {
        NailProductionTask task = tasks.latestTaskForOrder(tenantId, orderId);
        if (task == null) {
            return null;
        }
        List<ConsumerProgressView> progress = tasks.listProgress(tenantId, task.getId()).stream()
            .map(entry -> new ConsumerProgressView(entry.getNode(), entry.getNote(), entry.getCreateTime()))
            .toList();
        List<ConsumerInspectionView> inspections = tasks.listInspections(tenantId, task.getId()).stream()
            .map(inspection -> new ConsumerInspectionView(inspection.getRound(), inspection.getResult(),
                inspection.getCreateTime()))
            .toList();
        return new ConsumerProductionView(task.getRound(), task.getStatus(), task.getStartedTime(),
            task.getReadyTime(), task.getCreateTime(), progress, inspections);
    }

    private final NailFulfillmentMapper tasks;
    private final NailShipmentMapper shipments;
    private final NailArtisanMapper artisans;
    private final NailAssignmentMapper assignments;
    private final NailOrderStateService states;
    private final OutboxWriter outbox;
    private final ObjectMapper json;
    private final FulfillmentProperties properties;
    private final TransactionTemplate tx;

    public FulfillmentService(NailFulfillmentMapper tasks, NailShipmentMapper shipments,
        NailArtisanMapper artisans, NailAssignmentMapper assignments, NailOrderStateService states,
        OutboxWriter outbox, ObjectMapper json, FulfillmentProperties properties,
        PlatformTransactionManager transactionManager) {
        this.tasks = tasks;
        this.shipments = shipments;
        this.artisans = artisans;
        this.assignments = assignments;
        this.states = states;
        this.outbox = outbox;
        this.json = json;
        this.properties = properties;
        this.tx = new TransactionTemplate(transactionManager);
    }

    @Transactional(rollbackFor = Exception.class)
    public NailProductionTask startProduction(String tenantId, Long assignmentId, String requestId, Long actingUserId) {
        if (requestId == null || requestId.isBlank()) {
            throw new NailBusinessException(NailErrorCode.FULFILLMENT_INPUT_INVALID);
        }
        NailOrderAssignment assignment = assignments.find(tenantId, assignmentId);
        if (assignment == null) throw new NailBusinessException(NailErrorCode.ARTISAN_ASSIGNMENT_NOT_FOUND);
        if (!"ACCEPTED".equals(assignment.getStatus())) {
            throw new NailBusinessException(NailErrorCode.ARTISAN_ASSIGNMENT_STATE_INVALID);
        }
        NailArtisan artisan = requireArtisanForUser(tenantId, assignment.getArtisanId(), actingUserId);

        NailProductionTask latest = tasks.latestTaskForOrder(tenantId, assignment.getOrderId());
        String expectFulfillment;
        NailProductionTask task = new NailProductionTask();
        task.setId(IdWorker.getId());
        task.setTenantId(tenantId);
        task.setOrderId(assignment.getOrderId());
        task.setAssignmentId(assignmentId);
        task.setArtisanId(assignment.getArtisanId());
        if (latest == null) {
            task.setRound(1);
            expectFulfillment = "ACCEPTED";
        } else if ("REWORK".equals(latest.getStatus())) {
            task.setRound(latest.getRound() + 1);
            expectFulfillment = "REWORK";
        } else if ("PRODUCING".equals(latest.getStatus()) && latest.getAssignmentId().equals(assignmentId)) {
            return latest; // production already started for this assignment
        } else {
            throw new NailBusinessException(NailErrorCode.FULFILLMENT_STATE_INVALID);
        }
        task.setStatus("PRODUCING");
        try {
            tasks.insertTask(task);
        } catch (DuplicateKeyException raced) {
            NailProductionTask winner = tasks.findTaskByRound(tenantId, assignment.getOrderId(), task.getRound());
            if (winner != null && "PRODUCING".equals(winner.getStatus())
                && winner.getAssignmentId().equals(assignmentId)) {
                return winner;
            }
            throw new NailBusinessException(NailErrorCode.FULFILLMENT_REQUEST_CONFLICT);
        }
        states.apply(tenantId, assignment.getOrderId(),
            new NailOrderStateService.Expect(null, null, expectFulfillment, null),
            NailOrderStateService.Change.fulfillment("PRODUCING"),
            "PRODUCE_START", requestId, null, NailOrderStateService.OPERATOR_ARTISAN, artisan.getUserId(), null);
        return tasks.findTask(tenantId, task.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public NailProductionTask submitForInspection(String tenantId, Long taskId, String requestId, Long actingUserId) {
        if (requestId == null || requestId.isBlank()) {
            throw new NailBusinessException(NailErrorCode.FULFILLMENT_INPUT_INVALID);
        }
        NailProductionTask task = requireTask(tenantId, taskId);
        NailArtisan artisan = requireArtisanForUser(tenantId, task.getArtisanId(), actingUserId);
        if (!"PRODUCING".equals(task.getStatus())) {
            throw new NailBusinessException(NailErrorCode.FULFILLMENT_STATE_INVALID);
        }
        if (tasks.casTaskStatus(tenantId, taskId, "PRODUCING", "QUALITY_CHECK", false) != 1) {
            throw new NailBusinessException(NailErrorCode.FULFILLMENT_STATE_INVALID);
        }
        states.apply(tenantId, task.getOrderId(),
            new NailOrderStateService.Expect(null, null, "PRODUCING", null),
            NailOrderStateService.Change.fulfillment("QUALITY_CHECK"),
            "QC_SUBMIT", requestId, null, NailOrderStateService.OPERATOR_ARTISAN, artisan.getUserId(), null);
        return tasks.findTask(tenantId, taskId);
    }

    @Transactional(rollbackFor = Exception.class)
    public InspectionView recordInspection(String tenantId, Long taskId, List<InspectionItem> items,
        String requestId, Long inspectorId) {
        if (requestId == null || requestId.isBlank() || inspectorId == null
            || items == null || items.isEmpty() || items.size() > 50) {
            throw new NailBusinessException(NailErrorCode.FULFILLMENT_INPUT_INVALID);
        }
        for (InspectionItem item : items) {
            if (item == null || item.itemCode() == null || item.itemCode().isBlank()
                || item.result() == null || !ITEM_RESULTS.contains(item.result())) {
                throw new NailBusinessException(NailErrorCode.FULFILLMENT_INPUT_INVALID);
            }
        }
        NailProductionTask task = requireTask(tenantId, taskId);
        NailQualityInspection replayed = tasks.findInspectionByRequest(tenantId, taskId, task.getRound(), requestId);
        if (replayed != null) return view(tenantId, replayed);
        if (!"QUALITY_CHECK".equals(task.getStatus())) {
            throw new NailBusinessException(NailErrorCode.FULFILLMENT_STATE_INVALID);
        }

        boolean pass = items.stream().allMatch(item -> "PASS".equals(item.result()));
        List<String> failedCodes = items.stream()
            .filter(item -> "FAIL".equals(item.result())).map(InspectionItem::itemCode).toList();

        NailQualityInspection inspection = new NailQualityInspection();
        inspection.setId(IdWorker.getId());
        inspection.setTenantId(tenantId);
        inspection.setOrderId(task.getOrderId());
        inspection.setTaskId(taskId);
        inspection.setRound(task.getRound());
        inspection.setTemplateVersion("V1");
        inspection.setResult(pass ? "PASS" : "FAIL");
        inspection.setInspectorId(inspectorId);
        inspection.setRequestId(requestId);
        if (!failedCodes.isEmpty()) inspection.setFailReasons(writeJson(failedCodes));
        try {
            tasks.insertInspection(inspection);
        } catch (DuplicateKeyException raced) {
            NailQualityInspection winner = tasks.findInspectionByRequest(tenantId, taskId, task.getRound(), requestId);
            if (winner != null) return view(tenantId, winner);
            throw new NailBusinessException(NailErrorCode.FULFILLMENT_REQUEST_CONFLICT);
        }
        for (InspectionItem item : items) {
            NailQualityItem row = new NailQualityItem();
            row.setId(IdWorker.getId());
            row.setTenantId(tenantId);
            row.setInspectionId(inspection.getId());
            row.setItemCode(item.itemCode());
            row.setResult(item.result());
            row.setNote(item.note());
            tasks.insertItem(row);
        }

        String toStatus = pass ? "READY_TO_SHIP" : "REWORK";
        if (tasks.casTaskStatus(tenantId, taskId, "QUALITY_CHECK", toStatus, pass) != 1) {
            throw new NailBusinessException(NailErrorCode.FULFILLMENT_STATE_INVALID);
        }
        NailOrderStateService.OutboxEvent event = pass
            ? new NailOrderStateService.OutboxEvent("QC_PASSED", String.valueOf(taskId),
                Map.of("orderId", task.getOrderId(), "taskId", taskId, "round", task.getRound()))
            : null;
        states.apply(tenantId, task.getOrderId(),
            new NailOrderStateService.Expect(null, null, "QUALITY_CHECK", null),
            NailOrderStateService.Change.fulfillment(toStatus),
            "QC_RECORD", requestId, pass ? null : "QC FAIL " + String.join(",", failedCodes),
            NailOrderStateService.OPERATOR_OPERATOR, inspectorId,
            event == null ? null : List.of(event));
        return view(tenantId, tasks.findInspection(tenantId, taskId, task.getRound()));
    }

    @Transactional(rollbackFor = Exception.class)
    public NailShipment ship(String tenantId, Long orderId, String carrierCode, String trackingNo,
        String requestId, Long operatorId) {
        if (orderId == null || operatorId == null || isBlank(carrierCode) || isBlank(trackingNo)
            || requestId == null || requestId.isBlank() || trackingNo.length() > 40) {
            throw new NailBusinessException(NailErrorCode.FULFILLMENT_LOGISTICS_INVALID);
        }
        NailShipment existing = shipments.findByOrder(tenantId, orderId);
        if (existing != null) {
            if (requestId.equals(existing.getShipRequestId())) return existing;
            throw new NailBusinessException(NailErrorCode.FULFILLMENT_STATE_INVALID);
        }
        // QC gate: the order's current task round must carry a PASS inspection.
        NailProductionTask latest = tasks.latestTaskForOrder(tenantId, orderId);
        NailQualityInspection inspection = latest == null ? null
            : tasks.findInspection(tenantId, latest.getId(), latest.getRound());
        if (inspection == null || !"PASS".equals(inspection.getResult())) {
            throw new NailBusinessException(NailErrorCode.FULFILLMENT_QC_REQUIRED);
        }

        NailShipment shipment = new NailShipment();
        shipment.setId(IdWorker.getId());
        shipment.setTenantId(tenantId);
        shipment.setOrderId(orderId);
        shipment.setCarrierCode(carrierCode);
        shipment.setTrackingNo(trackingNo);
        shipment.setStatus("SHIPPED");
        shipment.setShipRequestId(requestId);
        shipment.setShippedTime(new Date());
        shipment.setAutoConfirmDeadline(
            Date.from(Instant.now().plus(java.time.Duration.ofDays(properties.getAutoConfirmDays()))));
        shipment.setOperatorId(operatorId);
        try {
            shipments.insert(shipment);
        } catch (DuplicateKeyException raced) {
            NailShipment winner = shipments.findByOrder(tenantId, orderId);
            if (winner != null && requestId.equals(winner.getShipRequestId())) return winner;
            throw new NailBusinessException(NailErrorCode.FULFILLMENT_STATE_INVALID);
        }
        states.apply(tenantId, orderId,
            new NailOrderStateService.Expect("CONFIRMED", null, "READY_TO_SHIP", null),
            NailOrderStateService.Change.fulfillment("SHIPPED"),
            "SHIP", requestId, null, NailOrderStateService.OPERATOR_OPERATOR, operatorId,
            List.of(new NailOrderStateService.OutboxEvent("ORDER_SHIPPED", String.valueOf(orderId),
                Map.of("orderId", orderId, "carrierCode", carrierCode, "trackingNo", trackingNo))));
        return shipments.find(tenantId, shipment.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public NailShipment recordLogisticsEvent(String tenantId, String carrierCode, String trackingNo, Date eventTime,
        String status, String description, String eventHash, String requestId) {
        if (isBlank(carrierCode) || isBlank(trackingNo) || isBlank(status) || isBlank(eventHash)
            || eventTime == null || requestId == null || requestId.isBlank()) {
            throw new NailBusinessException(NailErrorCode.FULFILLMENT_LOGISTICS_INVALID);
        }
        NailShipment shipment = shipments.findByTracking(tenantId, carrierCode, trackingNo);
        if (shipment == null) throw new NailBusinessException(NailErrorCode.FULFILLMENT_LOGISTICS_INVALID);
        if (shipments.findEventByHash(tenantId, shipment.getId(), eventHash) != null) {
            return shipments.find(tenantId, shipment.getId());
        }
        NailLogisticsEvent event = new NailLogisticsEvent();
        event.setId(IdWorker.getId());
        event.setTenantId(tenantId);
        event.setShipmentId(shipment.getId());
        event.setEventTime(eventTime);
        event.setStatus(status);
        event.setDescription(description);
        event.setEventHash(eventHash);
        try {
            shipments.insertEvent(event);
        } catch (DuplicateKeyException replayed) {
            return shipments.find(tenantId, shipment.getId());
        }
        if ("DELIVERED".equalsIgnoreCase(status.trim())) {
            completeDelivery(tenantId, shipment, requestId);
        }
        return shipments.find(tenantId, shipment.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public NailShipment confirmReceive(String tenantId, Long orderId, String requestId) {
        if (orderId == null || requestId == null || requestId.isBlank()) {
            throw new NailBusinessException(NailErrorCode.FULFILLMENT_INPUT_INVALID);
        }
        NailShipment shipment = shipments.findByOrder(tenantId, orderId);
        if (shipment == null) throw new NailBusinessException(NailErrorCode.FULFILLMENT_LOGISTICS_INVALID);
        if (!"SHIPPED".equals(shipment.getStatus())) {
            throw new NailBusinessException(NailErrorCode.FULFILLMENT_STATE_INVALID);
        }
        completeDelivery(tenantId, shipment, requestId);
        return shipments.find(tenantId, shipment.getId());
    }

    /** Auto-receive shipments past their auto-confirm deadline; each shipment is a separate transaction. */
    public int autoReceive() {
        int received = 0;
        for (NailShipment due : shipments.findAutoReceiveDue()) {
            try {
                Boolean done = tx.execute(status -> completeDelivery(due.getTenantId(), due,
                    "auto-receive-" + due.getId()));
                if (Boolean.TRUE.equals(done)) received++;
            } catch (RuntimeException failure) {
                log.warn("Failed to auto-receive shipment, tenantId={}, shipmentId={}, error={}",
                    due.getTenantId(), due.getId(), failure.getMessage());
            }
        }
        return received;
    }

    public TaskView taskView(String tenantId, Long taskId) {
        NailProductionTask task = requireTask(tenantId, taskId);
        List<InspectionView> inspections = new ArrayList<>();
        for (NailQualityInspection inspection : tasks.listInspections(tenantId, taskId)) {
            inspections.add(view(tenantId, inspection));
        }
        return new TaskView(task, tasks.listProgress(tenantId, taskId), inspections);
    }

    /**
     * SHIPPED -> DELIVERED shipment CAS coupled with the order completion
     * (fulfillment SHIPPED -> RECEIVED, order CONFIRMED -> COMPLETED + complete_time).
     * Returns false when another path already delivered the shipment.
     */
    private boolean completeDelivery(String tenantId, NailShipment shipment, String requestId) {
        if (shipments.casStatus(tenantId, shipment.getId(), "SHIPPED", "DELIVERED", true) != 1) {
            return false;
        }
        try {
            states.apply(tenantId, shipment.getOrderId(),
                new NailOrderStateService.Expect("CONFIRMED", null, "SHIPPED", null),
                new NailOrderStateService.Change("COMPLETED", null, "RECEIVED", null, null, true),
                "RECEIVE", requestId, null, NailOrderStateService.OPERATOR_SYSTEM, null,
                List.of(new NailOrderStateService.OutboxEvent("ORDER_DELIVERED",
                    String.valueOf(shipment.getOrderId()),
                    Map.of("orderId", shipment.getOrderId(), "shipmentId", shipment.getId()))));
        } catch (NailBusinessException conflict) {
            // A concurrent manual confirm or auto-receive may already have completed the order.
            if (!"RECEIVED".equals(states.require(tenantId, shipment.getOrderId()).getFulfillmentStatus())) {
                throw conflict;
            }
        }
        return true;
    }

    private InspectionView view(String tenantId, NailQualityInspection inspection) {
        return new InspectionView(inspection, tasks.listItems(tenantId, inspection.getId()));
    }

    private NailProductionTask requireTask(String tenantId, Long taskId) {
        if (taskId == null) throw new NailBusinessException(NailErrorCode.FULFILLMENT_INPUT_INVALID);
        NailProductionTask task = tasks.findTask(tenantId, taskId);
        if (task == null) throw new NailBusinessException(NailErrorCode.FULFILLMENT_TASK_NOT_FOUND);
        return task;
    }

    private NailArtisan requireArtisanForUser(String tenantId, Long artisanId, Long actingUserId) {
        if (actingUserId == null) throw new NailBusinessException(NailErrorCode.ARTISAN_FORBIDDEN);
        NailArtisan artisan = artisans.find(tenantId, artisanId);
        if (artisan == null || !artisan.getUserId().equals(actingUserId)) {
            throw new NailBusinessException(NailErrorCode.ARTISAN_FORBIDDEN);
        }
        return artisan;
    }

    private String writeJson(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException("Cannot serialize fulfillment JSON", e);
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
