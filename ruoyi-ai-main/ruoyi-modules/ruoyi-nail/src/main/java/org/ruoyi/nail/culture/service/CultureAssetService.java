package org.ruoyi.nail.culture.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import jakarta.validation.Validator;
import org.ruoyi.nail.catalog.media.StyleImageValidator;
import org.ruoyi.nail.culture.domain.CultureAsset;
import org.ruoyi.nail.culture.mapper.CultureContentMapper;
import org.ruoyi.nail.culture.mapper.CultureMapper;
import org.ruoyi.nail.culture.media.CulturePrivateStorage;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import static org.ruoyi.nail.culture.service.CultureContentTypes.*;

/** Owns file validation, private storage and independent review; controllers only marshal bytes. */
public class CultureAssetService {
    public static final int MAX_BYTES = 10 * 1024 * 1024;
    private final CultureContentMapper mapper;
    private final CultureMapper licenses;
    private final CultureCommands commands;
    private final CulturePrivateStorage storage;
    private final StyleImageValidator images;
    private final Validator validator;

    public CultureAssetService(CultureContentMapper mapper, CultureMapper licenses, CultureCommands commands,
                              CulturePrivateStorage storage, StyleImageValidator images, Validator validator) {
        this.mapper = mapper; this.licenses = licenses; this.commands = commands;
        this.storage = storage; this.images = images; this.validator = validator;
    }

    @Transactional(rollbackFor=Exception.class)
    public AssetView upload(String tenant, Long actor, Long ipId, AssetKind kind, byte[] bytes, String mime, String requestId) {
        CultureCommands.requireTenant(tenant);
        if (ipId == null || ipId <= 0 || kind == null || bytes == null || bytes.length == 0 || bytes.length > MAX_BYTES) invalid();
        byte[] derivative = null;
        String type;
        // 分流按内容判定而不是按声明的 Content-Type：客户端可能不发类型或把它固定成
        // application/octet-stream，用声明值分流会把授权原件 PDF 送进图片校验器。
        if (isPdf(bytes)) {
            // PDFs are archived and downloaded as attachments; never interpreted or rendered server-side.
            if (kind == AssetKind.IMAGE) invalid();
            type = "application/pdf";
        } else {
            var image = images.validate(bytes, mime);
            type = image.mimeType();
            if (kind == AssetKind.IMAGE) derivative = image.thumbnailBytes();
        }
        String digest = sha256(bytes);
        byte[] display = derivative;
        Long id = commands.execute(tenant, actor, requestId, "UPLOAD_ASSET",
            commands.hash(List.of(actor, ipId, kind, digest, type)), null, () -> {
                if (licenses.lockIp(tenant, ipId) == null) missing();
                Long assetId = IdWorker.getId();
                String base = "tenant/" + tenant + "/culture/" + assetId;
                var row = new CultureAsset();
                row.setId(assetId); row.setTenantId(tenant); row.setIpId(ipId); row.setAssetKind(kind.name());
                row.setOriginalKey(base + "/original");
                row.setDerivativeKey(display == null ? null : base + "/display.jpg");
                row.setContentSha256(digest); row.setByteSize(bytes.length); row.setMimeType(type); row.setUploadedBy(actor);
                // Cleanup on insert failure and on outer transaction rollback, including commit-time errors.
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override public void afterCompletion(int status) {
                        if (status != STATUS_COMMITTED) {
                            cleanup(row.getOriginalKey());
                            if (row.getDerivativeKey() != null) cleanup(row.getDerivativeKey());
                        }
                    }
                });
                storage.put(row.getOriginalKey(), bytes, type);
                if (display != null) storage.put(row.getDerivativeKey(), display, "image/jpeg");
                mapper.insertAsset(row);
                return assetId;
            });
        return view(require(tenant, id));
    }

    @Transactional(rollbackFor=Exception.class)
    public AssetView review(String tenant, Long actor, Long id, AssetReview input, String requestId) {
        if (input == null || !validator.validate(input).isEmpty() || id == null) invalid();
        commands.execute(tenant, actor, requestId, "REVIEW_ASSET", commands.hash(List.of(actor, id, input)), input.reason(), () -> {
            var asset = mapper.lockAsset(tenant, id);
            if (asset == null) missing();
            if (!"PENDING".equals(asset.getStatus())) conflict();
            if (actor.equals(asset.getUploadedBy())) throw new NailBusinessException(NailErrorCode.CULTURE_REVIEW_REQUIRED);
            String status = input.decision() == Decision.APPROVE ? "APPROVED" : "REJECTED";
            if (mapper.reviewAsset(tenant, id, status, actor, input.reason()) != 1) conflict();
            return id;
        });
        return view(require(tenant, id));
    }

    public List<AssetView> list(String tenant, Long ip, Long after) {
        CultureCommands.requireTenant(tenant);
        if (ip == null || ip <= 0 || after == null || after < 0) invalid();
        return mapper.assets(tenant, ip, after).stream().map(this::view).toList();
    }

    @Transactional(rollbackFor=Exception.class)
    public Download downloadOriginal(String tenant, Long actor, Long id, String requestId) {
        // Private original access leaves an audit receipt and never returns a URL.
        commands.execute(tenant, actor, requestId, "READ_ORIGINAL", commands.hash(List.of(actor, id)), null,
            () -> require(tenant, id).getId());
        var row = require(tenant, id);
        return new Download(storage.read(row.getOriginalKey(), MAX_BYTES), row.getMimeType());
    }
    public record Download(byte[] bytes, String mimeType) { }

    private CultureAsset require(String tenant, Long id) {
        CultureCommands.requireTenant(tenant);
        var row = mapper.asset(tenant, id); if (row == null) missing(); return row;
    }
    private AssetView view(CultureAsset row) {
        return new AssetView(row.getId().toString(), row.getIpId().toString(), AssetKind.valueOf(row.getAssetKind()),
            row.getContentSha256(), row.getByteSize(), row.getMimeType(), row.getStatus(), row.getReviewReason());
    }
    private void cleanup(String key) {
        try { storage.delete(key); }
        catch (RuntimeException failure) {
            org.slf4j.LoggerFactory.getLogger(CultureAssetService.class).warn("Culture rollback object cleanup failed; reconcile private orphan objects");
        }
    }
    static String sha256(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException("SHA-256 unavailable"); }
    }
    private static void invalid() { throw new NailBusinessException(NailErrorCode.CULTURE_INPUT_INVALID); }

    /** 授权原件 PDF 的魔数判定；图片分支不接受 PDF 内容。 */
    private static boolean isPdf(byte[] bytes) {
        return bytes.length >= 5 && bytes[0] == '%' && bytes[1] == 'P' && bytes[2] == 'D' && bytes[3] == 'F'
            && bytes[4] == '-';
    }
    private static void missing() { throw new NailBusinessException(NailErrorCode.CULTURE_NOT_FOUND); }
    private static void conflict() { throw new NailBusinessException(NailErrorCode.CULTURE_CONTENT_CONFLICT); }
}
