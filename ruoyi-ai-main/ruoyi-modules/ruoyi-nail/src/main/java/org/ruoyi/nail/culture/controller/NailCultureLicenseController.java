package org.ruoyi.nail.culture.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.culture.domain.LicenseTerms;
import org.ruoyi.nail.culture.service.CultureLicenseService;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/nail/culture")
@RequiredArgsConstructor
public class NailCultureLicenseController {
    private final CultureLicenseService service;
    private final NailOperatorProvider operators;

    @GetMapping("/ips") @SaCheckPermission("nail:culture:list")
    public R<List<CultureLicenseService.IpView>> ips(@RequestParam(defaultValue = "0") Long afterId) {
        return R.ok(service.listIps(TenantHelper.getTenantId(), afterId));
    }

    @PostMapping("/ips") @SaCheckPermission("nail:culture:edit")
    public R<String> createIp(@Valid @RequestBody CultureLicenseService.IpRegistration input, @RequestHeader("X-Request-Id") String requestId) {
        return R.ok("登记成功", service.registerIp(TenantHelper.getTenantId(), operators.currentUserId(), input, requestId));
    }

    @GetMapping("/ips/{ipId}/licenses") @SaCheckPermission("nail:culture:list")
    public R<List<CultureLicenseService.LicenseView>> licenses(@PathVariable Long ipId, @RequestParam(required = false) Integer beforeVersion) {
        return R.ok(service.licenses(TenantHelper.getTenantId(), ipId, beforeVersion));
    }

    @PostMapping("/ips/{ipId}/licenses") @SaCheckPermission("nail:culture:license")
    public R<CultureLicenseService.LicenseView> register(@PathVariable Long ipId, @Valid @RequestBody LicenseTerms terms,
        @RequestHeader("X-Request-Id") String requestId) {
        return R.ok(service.registerLicense(TenantHelper.getTenantId(), operators.currentUserId(), ipId, terms, requestId));
    }

    @GetMapping("/licenses/{id}") @SaCheckPermission("nail:culture:list")
    public R<CultureLicenseService.LicenseView> get(@PathVariable Long id) { return R.ok(service.getLicense(TenantHelper.getTenantId(), id)); }

    @GetMapping("/licenses/expiring") @SaCheckPermission("nail:culture:list")
    public R<List<CultureLicenseService.LicenseView>> expiring(@RequestParam(defaultValue="30") int days) {
        return R.ok(service.expiring(TenantHelper.getTenantId(), days));
    }

    @PostMapping("/licenses/{id}/revoke") @SaCheckPermission("nail:culture:license")
    public R<CultureLicenseService.LicenseView> revoke(@PathVariable Long id, @Valid @RequestBody Revoke input,
        @RequestHeader("X-Request-Id") String requestId) {
        return R.ok(service.revoke(TenantHelper.getTenantId(), operators.currentUserId(), id, input.reason(), requestId));
    }

    @GetMapping("/usage") @SaCheckPermission("nail:culture:usage")
    public R<List<CultureLicenseService.UsageView>> usage(@RequestParam LicenseTerms.Subject subject, @RequestParam Long subjectId) {
        return R.ok(service.usages(TenantHelper.getTenantId(), subject, subjectId));
    }

    public record Revoke(@NotNull CultureLicenseService.RevocationReason reason) { }
}
