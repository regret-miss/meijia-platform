package org.ruoyi.nail.artisan.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.artisan.domain.NailArtisan;
import org.ruoyi.nail.artisan.domain.NailArtisanCapacity;
import org.ruoyi.nail.artisan.domain.NailArtisanSkill;
import org.ruoyi.nail.artisan.service.ArtisanService;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

/** Admin endpoints for artisan certification, capacity budgeting and skills. */
@RestController
@RequestMapping("/nail/artisans")
@RequiredArgsConstructor
public class NailArtisanAdminController {

    private final ArtisanService artisans;
    private final NailOperatorProvider operators;

    public record RegisterInput(Long userId, String displayName, String phoneCipher) {}
    public record StatusInput(String action) {}
    public record CapacityInput(String workDate, Integer capacity) {}
    public record SkillInput(String craftCode, String level) {}

    @PostMapping
    @SaCheckPermission("nail:artisan:create")
    public R<NailArtisan> register(@RequestBody RegisterInput input, @RequestHeader("X-Request-Id") String requestId) {
        return R.ok(artisans.register(TenantHelper.getTenantId(), input.userId(), input.displayName(),
            input.phoneCipher(), requestId));
    }

    @PostMapping("/{artisanId}/status")
    @SaCheckPermission("nail:artisan:status")
    public R<NailArtisan> status(@PathVariable long artisanId, @RequestBody StatusInput input,
        @RequestHeader("X-Request-Id") String requestId) {
        String tenantId = TenantHelper.getTenantId();
        Long operatorId = operators.currentUserId();
        NailArtisan artisan;
        if ("ACTIVATE".equalsIgnoreCase(input.action())) {
            artisan = artisans.activate(tenantId, artisanId, requestId, operatorId);
        } else if ("SUSPEND".equalsIgnoreCase(input.action())) {
            artisan = artisans.suspend(tenantId, artisanId, requestId, operatorId);
        } else {
            throw new NailBusinessException(NailErrorCode.ARTISAN_INPUT_INVALID);
        }
        return R.ok(artisan);
    }

    @PostMapping("/{artisanId}/capacity")
    @SaCheckPermission("nail:artisan:edit")
    public R<NailArtisanCapacity> capacity(@PathVariable long artisanId, @RequestBody CapacityInput input,
        @RequestHeader("X-Request-Id") String requestId) {
        LocalDate workDate;
        try {
            workDate = LocalDate.parse(input.workDate());
        } catch (DateTimeParseException | NullPointerException invalid) {
            throw new NailBusinessException(NailErrorCode.ARTISAN_INPUT_INVALID);
        }
        if (input.capacity() == null) throw new NailBusinessException(NailErrorCode.ARTISAN_INPUT_INVALID);
        return R.ok(artisans.upsertCapacity(TenantHelper.getTenantId(), artisanId, workDate, input.capacity(),
            requestId, operators.currentUserId()));
    }

    @PostMapping("/{artisanId}/skills")
    @SaCheckPermission("nail:artisan:edit")
    public R<NailArtisanSkill> skill(@PathVariable long artisanId, @RequestBody SkillInput input,
        @RequestHeader("X-Request-Id") String requestId) {
        return R.ok(artisans.addSkill(TenantHelper.getTenantId(), artisanId, input.craftCode(), input.level(),
            requestId, operators.currentUserId()));
    }

    @GetMapping
    @SaCheckPermission("nail:artisan:list")
    public R<List<NailArtisan>> list(@RequestParam(required = false) String status,
        @RequestParam(defaultValue = "50") int limit) {
        return R.ok(artisans.list(TenantHelper.getTenantId(), status, limit));
    }
}
