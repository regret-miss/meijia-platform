package org.ruoyi.nail.social.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.social.mapper.ConsumerSocialMapper;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/nail/miniprogram")
@RequiredArgsConstructor
public class NailMiniProgramAdminController {
    private static final String DEFAULT_TENANT = "000000";
    private final ConsumerSocialMapper mapper;

    private String currentTenant() {
        String t = TenantHelper.getTenantId();
        return (t == null || t.isBlank()) ? DEFAULT_TENANT : t;
    }

    @GetMapping("/overview")
    @SaCheckPermission("nail:miniprogram:overview")
    public R<Map<String, Long>> overview() {
        String tenantId = currentTenant();
        Map<String, Long> res = new LinkedHashMap<>();
        res.put("totalProducts", mapper.countProducts(tenantId));
        res.put("totalOrders", mapper.countOrders(tenantId));
        res.put("totalUsers", mapper.countConsumers());
        res.put("wechatAuthorizedUsers", mapper.countWechatAuthorizedUsers());
        res.put("todayLoginCount", mapper.countTodayLoginLogs(tenantId));
        res.put("totalLoginLogs", mapper.countTotalLoginLogs(tenantId));
        res.put("totalPosts", mapper.countPosts(tenantId));
        res.put("activePosts", mapper.countActivePosts(tenantId));
        res.put("totalComments", mapper.countComments(tenantId));
        res.put("totalCartItems", mapper.countCartItems(tenantId));
        res.put("totalFavorites", mapper.countFavorites(tenantId));
        res.put("totalHistory", mapper.countHistory(tenantId));
        res.put("totalAiArtworks", mapper.countAiArtworks(tenantId));
        return R.ok(res);
    }

    // ===== Cart / Favorites / History =====
    @GetMapping("/carts")
    @SaCheckPermission("nail:miniprogram:cart")
    public R<List<ConsumerSocialMapper.AdminCartRow>> listCarts(@RequestParam(required = false) String keyword) {
        return R.ok(mapper.adminListCarts(currentTenant(), keyword));
    }

    @DeleteMapping("/carts/{id}")
    @SaCheckPermission("nail:miniprogram:cart")
    public R<Void> deleteCart(@PathVariable long id) {
        mapper.adminDeleteCart(currentTenant(), id);
        return R.ok();
    }

    @GetMapping("/favorites")
    @SaCheckPermission("nail:miniprogram:cart")
    public R<List<ConsumerSocialMapper.AdminFavoriteRow>> listFavorites(@RequestParam(required = false) String keyword) {
        return R.ok(mapper.adminListFavorites(currentTenant(), keyword));
    }

    @DeleteMapping("/favorites/{id}")
    @SaCheckPermission("nail:miniprogram:cart")
    public R<Void> deleteFavorite(@PathVariable long id) {
        mapper.adminDeleteFavorite(currentTenant(), id);
        return R.ok();
    }

    @GetMapping("/history")
    @SaCheckPermission("nail:miniprogram:cart")
    public R<List<ConsumerSocialMapper.AdminHistoryRow>> listHistory(@RequestParam(required = false) String keyword) {
        return R.ok(mapper.adminListHistory(currentTenant(), keyword));
    }

    // ===== Users + Auth Logs + Detail + Status + Force Logout =====
    @GetMapping("/users")
    @SaCheckPermission("nail:miniprogram:users")
    public R<List<ConsumerSocialMapper.AdminUserRow>> listUsers(
        @RequestParam(required = false) String keyword,
        @RequestParam(required = false) String authStatus) {
        return R.ok(mapper.adminListUsers(keyword, authStatus));
    }

    @GetMapping("/users/{consumerId}/detail")
    @SaCheckPermission("nail:miniprogram:users")
    public R<Map<String, Object>> userDetail(@PathVariable long consumerId) {
        String tenantId = currentTenant();
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("nickname", mapper.findDisplayName(consumerId));
        res.put("profile", mapper.findProfileExt(consumerId));
        res.put("identities", mapper.adminListUserIdentities(consumerId));
        res.put("loginLogs", mapper.adminListUserLoginLogs(consumerId));
        res.put("orders", mapper.adminListUserOrders(tenantId, consumerId));
        res.put("carts", mapper.listCart(tenantId, consumerId));
        res.put("favorites", mapper.listFavorites(tenantId, consumerId, null));
        res.put("aiArtworks", mapper.listMyAiArtworks(tenantId, consumerId));
        return R.ok(res);
    }

    @PutMapping("/users/{consumerId}/status")
    @SaCheckPermission("nail:miniprogram:users")
    public R<Void> updateUserStatus(@PathVariable long consumerId, @RequestBody Map<String, String> body) {
        String status = "DISABLED".equalsIgnoreCase(body.get("status")) ? "DISABLED" : "ACTIVE";
        mapper.adminUpdateConsumerStatus(consumerId, status);
        if ("DISABLED".equals(status)) {
            mapper.bumpConsumerSessionEpoch(consumerId);
        }
        mapper.insertAdminAuthAudit(
            IdWorker.getId(), consumerId, currentTenant(),
            "DISABLED".equals(status) ? "ADMIN_DISABLE" : "ADMIN_ENABLE",
            "ADMIN", "SUCCESS",
            "admin-status-" + IdWorker.getId(),
            "0000000000000000000000000000000000000000000000000000000000000000"
        );
        return R.ok();
    }

    @PostMapping("/users/{consumerId}/force-logout")
    @SaCheckPermission("nail:miniprogram:users")
    public R<Void> forceLogoutUser(@PathVariable long consumerId) {
        mapper.bumpConsumerSessionEpoch(consumerId);
        mapper.insertAdminAuthAudit(
            IdWorker.getId(), consumerId, currentTenant(),
            "FORCE_LOGOUT", "ADMIN", "SUCCESS",
            "admin-logout-" + IdWorker.getId(),
            "0000000000000000000000000000000000000000000000000000000000000000"
        );
        return R.ok();
    }

    @GetMapping("/auth-logs")
    @SaCheckPermission("nail:miniprogram:users")
    public R<List<ConsumerSocialMapper.AdminLoginLogRow>> listAuthLogs(
        @RequestParam(required = false) String keyword,
        @RequestParam(required = false) String action,
        @RequestParam(required = false) String identityType,
        @RequestParam(required = false) String outcome) {
        return R.ok(mapper.adminListAuthLogs(currentTenant(), keyword, action, identityType, outcome));
    }

    // ===== Banners CRUD =====
    @GetMapping("/banners")
    @SaCheckPermission("nail:miniprogram:banners")
    public R<List<ConsumerSocialMapper.BannerRow>> listBanners(@RequestParam(required = false) String slot) {
        return R.ok(mapper.adminListBanners(currentTenant(), slot));
    }

    @PostMapping("/banners")
    @SaCheckPermission("nail:miniprogram:banners")
    public R<ConsumerSocialMapper.BannerRow> createBanner(@Valid @RequestBody BannerInput body) {
        var row = toBannerRow(null, body);
        mapper.insertBanner(row);
        return R.ok(row);
    }

    @PutMapping("/banners/{id}")
    @SaCheckPermission("nail:miniprogram:banners")
    public R<ConsumerSocialMapper.BannerRow> updateBanner(@PathVariable long id, @Valid @RequestBody BannerInput body) {
        var row = toBannerRow(id, body);
        mapper.updateBanner(row);
        return R.ok(row);
    }

    @DeleteMapping("/banners/{id}")
    @SaCheckPermission("nail:miniprogram:banners")
    public R<Void> deleteBanner(@PathVariable long id) {
        mapper.deleteBanner(currentTenant(), id);
        return R.ok();
    }

    private ConsumerSocialMapper.BannerRow toBannerRow(Long id, BannerInput body) {
        var row = new ConsumerSocialMapper.BannerRow();
        row.setId(id);
        row.setTenantId(currentTenant());
        row.setSlot(body.slot() == null || body.slot().isBlank() ? "SHOP_BANNER" : body.slot());
        row.setTitle(body.title().trim());
        row.setSubtitle(body.subtitle() == null ? "" : body.subtitle().trim());
        row.setCtaText(body.ctaText() == null || body.ctaText().isBlank() ? "去看看" : body.ctaText().trim());
        row.setImageUrl(body.imageUrl() == null ? "" : body.imageUrl().trim());
        row.setLinkUrl(body.linkUrl() == null ? "" : body.linkUrl().trim());
        row.setLinkedProductId(body.linkedProductId());
        row.setSort(body.sort() == null ? 0 : body.sort());
        row.setStatus("1".equals(body.status()) ? "1" : "0");
        return row;
    }

    // ===== Station Notifications Push =====
    @GetMapping("/notifications")
    @SaCheckPermission("nail:miniprogram:notices")
    public R<List<ConsumerSocialMapper.AdminNotificationRow>> listNotifications() {
        return R.ok(mapper.adminListNotifications(currentTenant()));
    }

    @PostMapping("/notifications/send")
    @SaCheckPermission("nail:miniprogram:notices")
    public R<Map<String, Object>> sendNotification(@Valid @RequestBody SendNoticeInput body) {
        String tenantId = currentTenant();
        List<Long> targetIds = body.consumerId() != null
            ? List.of(body.consumerId())
            : mapper.listAllActiveConsumerIds();
        String bizType = body.bizType() == null || body.bizType().isBlank() ? "ACTIVITY" : body.bizType().toUpperCase(Locale.ROOT);
        int sent = 0;
        long bizId = System.currentTimeMillis();
        for (Long cid : targetIds) {
            mapper.insertNotification(IdWorker.getId(), tenantId, cid, "MP_MANUAL_PUSH",
                body.title().trim(), body.body().trim(), bizType, bizId);
            sent++;
        }
        return R.ok(Map.of("sentCount", sent));
    }

    // ===== AI Artworks Moderation =====
    @GetMapping("/ai-artworks")
    @SaCheckPermission("nail:miniprogram:ai")
    public R<List<ConsumerSocialMapper.AiArtworkRow>> listAiArtworks(@RequestParam(required = false) String keyword) {
        return R.ok(mapper.adminListAiArtworks(currentTenant(), keyword));
    }

    @PutMapping("/ai-artworks/{id}/featured")
    @SaCheckPermission("nail:miniprogram:ai")
    public R<Void> setArtworkFeatured(@PathVariable long id, @RequestBody Map<String, Boolean> body) {
        mapper.adminUpdateAiArtworkFeatured(currentTenant(), id, Boolean.TRUE.equals(body.get("featured")));
        return R.ok();
    }

    @DeleteMapping("/ai-artworks/{id}")
    @SaCheckPermission("nail:miniprogram:ai")
    public R<Void> deleteAiArtwork(@PathVariable long id) {
        mapper.adminDeleteAiArtwork(currentTenant(), id);
        return R.ok();
    }

    public record BannerInput(
        String slot,
        @NotBlank @Size(max = 120) String title,
        String subtitle,
        String ctaText,
        String imageUrl,
        String linkUrl,
        Long linkedProductId,
        Integer sort,
        String status
    ) {}

    public record SendNoticeInput(
        Long consumerId,
        @NotBlank @Size(max = 100) String title,
        @NotBlank @Size(max = 500) String body,
        String bizType
    ) {}
}
