package org.ruoyi.nail.artisan.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.nail.artisan.config.ArtisanProperties;
import org.ruoyi.nail.artisan.domain.NailArtisan;
import org.ruoyi.nail.artisan.domain.NailArtisanCapacity;
import org.ruoyi.nail.artisan.domain.NailAssignmentEvent;
import org.ruoyi.nail.artisan.domain.NailOrderAssignment;
import org.ruoyi.nail.artisan.mapper.NailArtisanMapper;
import org.ruoyi.nail.artisan.mapper.NailAssignmentMapper;
import org.ruoyi.nail.notification.service.OutboxWriter;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.trade.service.NailOrderStateService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * Dispatch workflow: an operator offers a CONFIRMED+UNASSIGNED order to an ACTIVE artisan, the
 * artisan accepts (consuming one daily capacity slot) or rejects within the offer deadline, and
 * the scheduled job expires overdue offers. Order fulfillment moves only via NailOrderStateService.
 */
@Slf4j
@Service
public class AssignmentService {

    private final NailArtisanMapper artisans;
    private final NailAssignmentMapper assignments;
    private final NailOrderStateService states;
    private final OutboxWriter outbox;
    private final ArtisanProperties properties;
    private final TransactionTemplate tx;

    public AssignmentService(NailArtisanMapper artisans, NailAssignmentMapper assignments,
        NailOrderStateService states, OutboxWriter outbox, ArtisanProperties properties,
        PlatformTransactionManager transactionManager) {
        this.artisans = artisans;
        this.assignments = assignments;
        this.states = states;
        this.outbox = outbox;
        this.properties = properties;
        this.tx = new TransactionTemplate(transactionManager);
    }

    @Transactional(rollbackFor = Exception.class)
    public NailOrderAssignment dispatch(String tenantId, Long orderId, Long artisanId, String requestId, Long operatorId) {
        if (orderId == null || artisanId == null || requestId == null || requestId.isBlank() || operatorId == null) {
            throw new NailBusinessException(NailErrorCode.ARTISAN_INPUT_INVALID);
        }
        NailOrderAssignment replayed = assignments.findByOrderAndRequest(tenantId, orderId, requestId);
        if (replayed != null) return replayed;

        NailArtisan artisan = artisans.find(tenantId, artisanId);
        if (artisan == null) throw new NailBusinessException(NailErrorCode.ARTISAN_NOT_FOUND);
        if (!"ACTIVE".equals(artisan.getStatus())) {
            throw new NailBusinessException(NailErrorCode.ARTISAN_STATE_INVALID);
        }
        // P0: orders carry no craft code yet, so dispatch requires only ACTIVE status.
        NailAssignmentMapper.DispatchOrder order = assignments.findOrderForDispatch(tenantId, orderId);
        if (order == null) throw new NailBusinessException(NailErrorCode.TRADE_ORDER_NOT_FOUND);
        if (!"CONFIRMED".equals(order.getOrderStatus()) || !"UNASSIGNED".equals(order.getFulfillmentStatus())) {
            throw new NailBusinessException(NailErrorCode.TRADE_STATE_INVALID);
        }
        requireFreeSlot(tenantId, artisanId, LocalDate.now(ZoneOffset.UTC));

        NailOrderAssignment assignment = new NailOrderAssignment();
        assignment.setId(IdWorker.getId());
        assignment.setTenantId(tenantId);
        assignment.setOrderId(orderId);
        assignment.setArtisanId(artisanId);
        assignment.setAttempt(nextAttempt(tenantId, orderId));
        assignment.setStatus("OFFERED");
        assignment.setOfferRequestId(requestId);
        assignment.setOfferedTime(new Date());
        assignment.setDeadlineTime(Date.from(Instant.now().plus(properties.getAcceptTtl())));
        assignment.setOperatorId(operatorId);
        try {
            assignments.insert(assignment);
        } catch (DuplicateKeyException raced) {
            NailOrderAssignment winner = assignments.findByOrderAndRequest(tenantId, orderId, requestId);
            if (winner != null) return winner;
            throw new NailBusinessException(NailErrorCode.ARTISAN_REQUEST_CONFLICT);
        }
        states.apply(tenantId, orderId,
            new NailOrderStateService.Expect("CONFIRMED", null, "UNASSIGNED", null),
            NailOrderStateService.Change.fulfillment("ASSIGNED"),
            "DISPATCH", requestId, null, NailOrderStateService.OPERATOR_OPERATOR, operatorId,
            List.of(new NailOrderStateService.OutboxEvent("ORDER_DISPATCHED", String.valueOf(assignment.getId()),
                Map.of("orderId", orderId, "artisanId", artisanId, "assignmentId", assignment.getId()))));
        assignments.insertEvent(event(tenantId, assignment.getId(), "OFFER", null, "OFFERED",
            requestId, null, NailOrderStateService.OPERATOR_OPERATOR, operatorId));
        return assignments.find(tenantId, assignment.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public NailOrderAssignment accept(String tenantId, Long assignmentId, String requestId, Long actingUserId) {
        NailOrderAssignment assignment = requireAssignment(tenantId, assignmentId);
        NailArtisan artisan = requireArtisanForUser(tenantId, assignment.getArtisanId(), actingUserId);
        if (!"OFFERED".equals(assignment.getStatus()) || !assignment.getDeadlineTime().after(new Date())) {
            throw new NailBusinessException(NailErrorCode.ARTISAN_ASSIGNMENT_STATE_INVALID);
        }
        // The slot checked (advisory) at dispatch time is consumed here.
        java.sql.Date workDate = java.sql.Date.valueOf(
            assignment.getOfferedTime().toInstant().atZone(ZoneOffset.UTC).toLocalDate());
        if (artisans.consumeCapacity(tenantId, assignment.getArtisanId(), workDate) != 1) {
            throw new NailBusinessException(NailErrorCode.ARTISAN_CAPACITY_EXCEEDED);
        }
        if (assignments.casStatus(tenantId, assignmentId, "OFFERED", "ACCEPTED", null, true) != 1) {
            throw new NailBusinessException(NailErrorCode.ARTISAN_ASSIGNMENT_STATE_INVALID);
        }
        assignments.insertEvent(event(tenantId, assignmentId, "ACCEPT", "OFFERED", "ACCEPTED",
            requestId, null, NailOrderStateService.OPERATOR_ARTISAN, artisan.getUserId()));
        states.apply(tenantId, assignment.getOrderId(),
            new NailOrderStateService.Expect("CONFIRMED", null, "ASSIGNED", null),
            NailOrderStateService.Change.fulfillment("ACCEPTED"),
            "ASSIGN_ACCEPT", requestId, null, NailOrderStateService.OPERATOR_ARTISAN, artisan.getUserId(),
            List.of(new NailOrderStateService.OutboxEvent("ORDER_ACCEPTED", String.valueOf(assignmentId),
                Map.of("orderId", assignment.getOrderId(), "assignmentId", assignmentId))));
        return assignments.find(tenantId, assignmentId);
    }

    @Transactional(rollbackFor = Exception.class)
    public NailOrderAssignment reject(String tenantId, Long assignmentId, String requestId, String reason,
        Long actingUserId) {
        NailOrderAssignment assignment = requireAssignment(tenantId, assignmentId);
        NailArtisan artisan = requireArtisanForUser(tenantId, assignment.getArtisanId(), actingUserId);
        if (!"OFFERED".equals(assignment.getStatus())) {
            throw new NailBusinessException(NailErrorCode.ARTISAN_ASSIGNMENT_STATE_INVALID);
        }
        if (assignments.casStatus(tenantId, assignmentId, "OFFERED", "REJECTED", reason, false) != 1) {
            throw new NailBusinessException(NailErrorCode.ARTISAN_ASSIGNMENT_STATE_INVALID);
        }
        assignments.insertEvent(event(tenantId, assignmentId, "REJECT", "OFFERED", "REJECTED",
            requestId, reason, NailOrderStateService.OPERATOR_ARTISAN, artisan.getUserId()));
        // Rejection returns the order to the unassigned pool for re-dispatch (next attempt).
        states.apply(tenantId, assignment.getOrderId(),
            new NailOrderStateService.Expect("CONFIRMED", null, "ASSIGNED", null),
            NailOrderStateService.Change.fulfillment("UNASSIGNED"),
            "ASSIGN_REJECT", requestId, reason, NailOrderStateService.OPERATOR_ARTISAN, artisan.getUserId(), null);
        return assignments.find(tenantId, assignmentId);
    }

    /** Expires overdue offers across tenants; each offer is a separate transaction. */
    public int expireOverdue() {
        int expired = 0;
        for (NailOrderAssignment overdue : assignments.findOverdue()) {
            try {
                Boolean done = tx.execute(status -> expireOne(overdue));
                if (Boolean.TRUE.equals(done)) expired++;
            } catch (RuntimeException failure) {
                log.warn("Failed to expire assignment, tenantId={}, assignmentId={}, error={}",
                    overdue.getTenantId(), overdue.getId(), failure.getMessage());
            }
        }
        return expired;
    }

    private boolean expireOne(NailOrderAssignment overdue) {
        if (assignments.casStatus(overdue.getTenantId(), overdue.getId(), "OFFERED", "EXPIRED", null, false) != 1) {
            return false;
        }
        String requestId = "expire-" + overdue.getId();
        assignments.insertEvent(event(overdue.getTenantId(), overdue.getId(), "EXPIRE",
            "OFFERED", "EXPIRED", requestId, null, NailOrderStateService.OPERATOR_SYSTEM, null));
        states.apply(overdue.getTenantId(), overdue.getOrderId(),
            new NailOrderStateService.Expect("CONFIRMED", null, "ASSIGNED", null),
            NailOrderStateService.Change.fulfillment("UNASSIGNED"),
            "ASSIGN_EXPIRE", requestId, null, NailOrderStateService.OPERATOR_SYSTEM, null, null);
        return true;
    }

    public List<NailOrderAssignment> pendingForActor(String tenantId, Long actingUserId) {
        NailArtisan artisan = artisans.findByUser(tenantId, actingUserId);
        if (artisan == null) throw new NailBusinessException(NailErrorCode.ARTISAN_NOT_FOUND);
        return assignments.listPending(tenantId, artisan.getId());
    }

    public List<NailOrderAssignment> listByOrder(String tenantId, Long orderId) {
        return assignments.listByOrder(tenantId, orderId);
    }

    private void requireFreeSlot(String tenantId, Long artisanId, LocalDate workDate) {
        NailArtisanCapacity capacity = artisans.findCapacity(tenantId, artisanId, java.sql.Date.valueOf(workDate));
        if (capacity == null || capacity.getUsed() >= capacity.getCapacity()) {
            throw new NailBusinessException(NailErrorCode.ARTISAN_CAPACITY_EXCEEDED);
        }
    }

    private int nextAttempt(String tenantId, Long orderId) {
        Integer max = assignments.maxAttempt(tenantId, orderId);
        return (max == null ? 0 : max) + 1;
    }

    private NailOrderAssignment requireAssignment(String tenantId, Long assignmentId) {
        if (assignmentId == null) throw new NailBusinessException(NailErrorCode.ARTISAN_INPUT_INVALID);
        NailOrderAssignment assignment = assignments.find(tenantId, assignmentId);
        if (assignment == null) throw new NailBusinessException(NailErrorCode.ARTISAN_ASSIGNMENT_NOT_FOUND);
        return assignment;
    }

    /** The acting admin account must map to the assigned artisan row, otherwise ARTISAN_FORBIDDEN. */
    private NailArtisan requireArtisanForUser(String tenantId, Long artisanId, Long actingUserId) {
        if (actingUserId == null) throw new NailBusinessException(NailErrorCode.ARTISAN_FORBIDDEN);
        NailArtisan artisan = artisans.find(tenantId, artisanId);
        if (artisan == null || !artisan.getUserId().equals(actingUserId)) {
            throw new NailBusinessException(NailErrorCode.ARTISAN_FORBIDDEN);
        }
        return artisan;
    }

    private static NailAssignmentEvent event(String tenantId, Long assignmentId, String operation, String fromStatus,
        String toStatus, String requestId, String reason, String operatorType, Long operatorId) {
        NailAssignmentEvent event = new NailAssignmentEvent();
        event.setId(IdWorker.getId());
        event.setTenantId(tenantId);
        event.setAssignmentId(assignmentId);
        event.setOperation(operation);
        event.setFromStatus(fromStatus);
        event.setToStatus(toStatus);
        event.setRequestId(requestId);
        event.setReason(reason);
        event.setOperatorType(operatorType);
        event.setOperatorId(operatorId);
        return event;
    }
}
