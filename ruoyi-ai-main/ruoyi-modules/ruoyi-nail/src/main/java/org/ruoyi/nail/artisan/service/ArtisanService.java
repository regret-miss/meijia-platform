package org.ruoyi.nail.artisan.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.artisan.domain.NailArtisan;
import org.ruoyi.nail.artisan.domain.NailArtisanCapacity;
import org.ruoyi.nail.artisan.domain.NailArtisanSkill;
import org.ruoyi.nail.artisan.domain.NailAssignmentEvent;
import org.ruoyi.nail.artisan.mapper.NailArtisanMapper;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.trade.service.NailOrderStateService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/**
 * Artisan certification lifecycle: registration is idempotent per (tenant, create_request_id) and
 * per (tenant, user_id); status moves are guarded by CAS; the daily capacity budget is upserted
 * and consumed later by assignment acceptance.
 */
@Service
@RequiredArgsConstructor
public class ArtisanService {

    private static final Set<String> SKILL_LEVELS = Set.of("STANDARD", "SENIOR");

    private final NailArtisanMapper artisans;
    private final org.ruoyi.nail.artisan.mapper.NailAssignmentMapper assignments;

    @Transactional(rollbackFor = Exception.class)
    public NailArtisan register(String tenantId, Long userId, String displayName, String phoneCipher, String requestId) {
        if (userId == null || displayName == null || displayName.isBlank()
            || requestId == null || requestId.isBlank()) {
            throw new NailBusinessException(NailErrorCode.ARTISAN_INPUT_INVALID);
        }
        NailArtisan existing = artisans.findByRequest(tenantId, requestId);
        if (existing != null) return existing;
        NailArtisan artisan = new NailArtisan();
        artisan.setId(IdWorker.getId());
        artisan.setTenantId(tenantId);
        artisan.setUserId(userId);
        artisan.setDisplayName(displayName);
        artisan.setPhoneCipher(phoneCipher);
        artisan.setStatus("PENDING");
        artisan.setCreateRequestId(requestId);
        try {
            artisans.insert(artisan);
        } catch (DuplicateKeyException raced) {
            NailArtisan winner = artisans.findByRequest(tenantId, requestId);
            if (winner == null) winner = artisans.findByUser(tenantId, userId);
            if (winner != null) return winner;
            throw new NailBusinessException(NailErrorCode.ARTISAN_REQUEST_CONFLICT);
        }
        return artisan;
    }

    @Transactional(rollbackFor = Exception.class)
    public NailArtisan activate(String tenantId, Long artisanId, String requestId, Long operatorId) {
        return transition(tenantId, artisanId, "PENDING", "ACTIVE", "ACTIVATE", requestId, operatorId);
    }

    @Transactional(rollbackFor = Exception.class)
    public NailArtisan suspend(String tenantId, Long artisanId, String requestId, Long operatorId) {
        return transition(tenantId, artisanId, "ACTIVE", "SUSPENDED", "SUSPEND", requestId, operatorId);
    }

    private NailArtisan transition(String tenantId, Long artisanId, String fromStatus, String toStatus,
        String operation, String requestId, Long operatorId) {
        if (requestId == null || requestId.isBlank()) {
            throw new NailBusinessException(NailErrorCode.ARTISAN_INPUT_INVALID);
        }
        require(tenantId, artisanId);
        if (artisans.casStatus(tenantId, artisanId, fromStatus, toStatus) != 1) {
            throw new NailBusinessException(NailErrorCode.ARTISAN_STATE_INVALID);
        }
        assignments.insertEvent(event(tenantId, artisanId, operation, fromStatus, toStatus, requestId, null,
            NailOrderStateService.OPERATOR_OPERATOR, operatorId));
        return artisans.find(tenantId, artisanId);
    }

    @Transactional(rollbackFor = Exception.class)
    public NailArtisanCapacity upsertCapacity(String tenantId, Long artisanId, LocalDate workDate, int capacity,
        String requestId, Long operatorId) {
        require(tenantId, artisanId);
        if (workDate == null || capacity < 0 || capacity > 999 || requestId == null || requestId.isBlank()) {
            throw new NailBusinessException(NailErrorCode.ARTISAN_INPUT_INVALID);
        }
        NailArtisanCapacity row = new NailArtisanCapacity();
        row.setId(IdWorker.getId());
        row.setTenantId(tenantId);
        row.setArtisanId(artisanId);
        row.setWorkDate(java.sql.Date.valueOf(workDate));
        row.setCapacity(capacity);
        artisans.upsertCapacity(row);
        return artisans.findCapacity(tenantId, artisanId, row.getWorkDate());
    }

    @Transactional(rollbackFor = Exception.class)
    public NailArtisanSkill addSkill(String tenantId, Long artisanId, String craftCode, String level,
        String requestId, Long operatorId) {
        require(tenantId, artisanId);
        if (craftCode == null || craftCode.isBlank() || requestId == null || requestId.isBlank()
            || level == null || !SKILL_LEVELS.contains(level)) {
            throw new NailBusinessException(NailErrorCode.ARTISAN_INPUT_INVALID);
        }
        NailArtisanSkill existing = artisans.findSkill(tenantId, artisanId, craftCode);
        if (existing != null) return existing;
        NailArtisanSkill skill = new NailArtisanSkill();
        skill.setId(IdWorker.getId());
        skill.setTenantId(tenantId);
        skill.setArtisanId(artisanId);
        skill.setCraftCode(craftCode);
        skill.setLevel(level);
        try {
            artisans.insertSkill(skill);
        } catch (DuplicateKeyException replayed) {
            return artisans.findSkill(tenantId, artisanId, craftCode);
        }
        return skill;
    }

    public List<NailArtisan> list(String tenantId, String status, int limit) {
        return artisans.list(tenantId, status, Math.min(Math.max(limit, 1), 100));
    }

    public NailArtisan require(String tenantId, Long artisanId) {
        NailArtisan artisan = artisans.find(tenantId, artisanId);
        if (artisan == null) throw new NailBusinessException(NailErrorCode.ARTISAN_NOT_FOUND);
        return artisan;
    }

    private NailAssignmentEvent event(String tenantId, Long subjectId, String operation, String fromStatus,
        String toStatus, String requestId, String reason, String operatorType, Long operatorId) {
        NailAssignmentEvent event = new NailAssignmentEvent();
        event.setId(IdWorker.getId());
        event.setTenantId(tenantId);
        event.setAssignmentId(subjectId);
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
