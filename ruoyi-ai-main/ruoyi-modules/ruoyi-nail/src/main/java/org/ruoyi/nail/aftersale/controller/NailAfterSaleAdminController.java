package org.ruoyi.nail.aftersale.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.aftersale.domain.NailAfterSale;
import org.ruoyi.nail.aftersale.mapper.NailAfterSaleMapper;
import org.ruoyi.nail.aftersale.service.AfterSaleEvidenceStorage;
import org.ruoyi.nail.aftersale.service.AfterSaleService;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Admin after-sale endpoints: rulings (approve/reject), evidence requests, refund/redo resolution
 * and archiving. The operator is the acting admin; money movement is executed by the payment domain.
 *
 * <p>门控必须跟 {@code nail.consumer}：它依赖的 {@code AfterSaleService} 等 bean 由
 * {@code ConsumerModuleConfiguration}/{@code OrderMessageConfiguration} 在消费者模块开启时创建，
 * 改成 trade 门控会导致消费者模块关闭时启动失败（缺 bean）。
 */
@RestController
@RequestMapping("/nail/aftersales")
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "nail.consumer", name = "enabled", havingValue = "true")
public class NailAfterSaleAdminController {

    private final AfterSaleService aftersales;
    private final AfterSaleEvidenceStorage evidenceStorage;
    private final NailAfterSaleMapper aftersaleMapper;
    private final NailOperatorProvider operators;

    @GetMapping
    @SaCheckPermission("nail:aftersale:list")
    public TableDataInfo<NailAfterSale> list(@RequestParam(required = false) String status, PageQuery pageQuery) {
        return aftersales.listByStatus(TenantHelper.getTenantId(), status, pageQuery);
    }

    @GetMapping("/{afterSaleId}")
    @SaCheckPermission("nail:aftersale:list")
    public R<AfterSaleService.AfterSaleDetail> detail(@PathVariable long afterSaleId) {
        return R.ok(aftersales.detail(TenantHelper.getTenantId(), afterSaleId));
    }

    /** 滞留看板：超时未办结的售后单（APPLIED/PROCESSING/WAITING_CUSTOMER），供运营升级处理。 */
    @GetMapping("/stale")
    @SaCheckPermission("nail:aftersale:list")
    public TableDataInfo<NailAfterSale> stale(@RequestParam(defaultValue = "48") int hours, PageQuery pageQuery) {
        return aftersales.listStale(TenantHelper.getTenantId(), hours, pageQuery);
    }

    @PostMapping("/{afterSaleId}/decide")
    @SaCheckPermission("nail:aftersale:review")
    public R<AfterSaleService.AfterSaleDetail> decide(@PathVariable long afterSaleId,
        @RequestHeader("X-Request-Id") String requestId, @RequestBody DecideBody body) {
        return R.ok(aftersales.decide(TenantHelper.getTenantId(), afterSaleId, requestId, operators.currentUserId(),
            body.decision(), body.note()));
    }

    @PostMapping("/{afterSaleId}/request-evidence")
    @SaCheckPermission("nail:aftersale:review")
    public R<AfterSaleService.AfterSaleDetail> requestEvidence(@PathVariable long afterSaleId,
        @RequestHeader("X-Request-Id") String requestId, @RequestBody(required = false) NoteBody body) {
        return R.ok(aftersales.requestEvidence(TenantHelper.getTenantId(), afterSaleId, requestId,
            operators.currentUserId(), body == null ? null : body.note()));
    }

    @PostMapping("/{afterSaleId}/resolve-refund")
    @SaCheckPermission("nail:aftersale:resolve")
    public R<AfterSaleService.AfterSaleDetail> resolveRefund(@PathVariable long afterSaleId,
        @RequestHeader("X-Request-Id") String requestId, @RequestBody ResolveRefundBody body) {
        return R.ok(aftersales.resolveWithRefund(TenantHelper.getTenantId(), afterSaleId, body.amountCents(),
            requestId, operators.currentUserId(), body.responsibilityType(), body.note()));
    }

    @PostMapping("/{afterSaleId}/resolve-redo")
    @SaCheckPermission("nail:aftersale:resolve")
    public R<AfterSaleService.AfterSaleDetail> resolveRedo(@PathVariable long afterSaleId,
        @RequestHeader("X-Request-Id") String requestId, @RequestBody ResolveRedoBody body) {
        return R.ok(aftersales.resolveWithRedo(TenantHelper.getTenantId(), afterSaleId, requestId,
            operators.currentUserId(), body.responsibilityType(), body.note()));
    }

    @PostMapping("/{afterSaleId}/close")
    @SaCheckPermission("nail:aftersale:resolve")
    public R<AfterSaleService.AfterSaleDetail> close(@PathVariable long afterSaleId,
        @RequestHeader("X-Request-Id") String requestId) {
        return R.ok(aftersales.close(TenantHelper.getTenantId(), afterSaleId, requestId, operators.currentUserId()));
    }

    /** 凭证原图：仅限本租户 nail/aftersale/ 域内的对象存储键。 */
    @GetMapping("/evidence/{evidenceId}/download")
    @SaCheckPermission("nail:aftersale:list")
    public ResponseEntity<byte[]> downloadEvidence(@PathVariable long evidenceId) {
        var evidence = aftersaleMapper.findEvidence(TenantHelper.getTenantId(), evidenceId);
        if (evidence == null) throw new NailBusinessException(NailErrorCode.AFTERSALE_NOT_FOUND);
        MediaType media = "image/png".equals(evidence.getMediaType())
            ? MediaType.IMAGE_PNG : MediaType.IMAGE_JPEG;
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(media)
            .header("X-Content-Type-Options", "nosniff")
            .body(evidenceStorage.read(evidence.getFileKey()));
    }

    public record DecideBody(String decision, String note) {}
    public record NoteBody(String note) {}
    public record ResolveRefundBody(Long amountCents, String responsibilityType, String note) {}
    public record ResolveRedoBody(String responsibilityType, String note) {}
}
