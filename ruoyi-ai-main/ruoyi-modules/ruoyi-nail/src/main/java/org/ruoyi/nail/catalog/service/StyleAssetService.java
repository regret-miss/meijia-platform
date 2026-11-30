package org.ruoyi.nail.catalog.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.utils.StringUtils;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.catalog.domain.NailStyleAsset;
import org.ruoyi.nail.catalog.domain.NailStyleAssetAudit;
import org.ruoyi.nail.catalog.dto.NailStyleAssetMetadataRequest;
import org.ruoyi.nail.catalog.dto.AdoptStyleAssetCommand;
import org.ruoyi.nail.catalog.dto.NailStyleAssetQuery;
import org.ruoyi.nail.catalog.dto.NailStyleAssetUploadRequest;
import org.ruoyi.nail.catalog.dto.NailStyleAssetVo;
import org.ruoyi.nail.catalog.mapper.NailStyleAssetAuditMapper;
import org.ruoyi.nail.catalog.mapper.NailStyleAssetMapper;
import org.ruoyi.nail.catalog.media.StoredStyleMedia;
import org.ruoyi.nail.catalog.media.StyleAssetMediaStorage;
import org.ruoyi.nail.catalog.media.StyleImageValidator;
import org.ruoyi.nail.catalog.media.ValidatedStyleImage;
import org.ruoyi.nail.shared.NailConstants;
import org.ruoyi.nail.shared.NailPageQueries;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.request.NailRequestIds;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.io.IOException;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class StyleAssetService {

    private static final String OP_CREATE = "CREATE";
    private static final String OP_UPDATE = "UPDATE";
    private static final String OP_DELETE = "DELETE";
    private static final String OP_ADOPT = "ADOPT";

    /** 列表缺省页大小兜底：pageSize 缺省时回落 20 条（与前端分页默认一致），避免 PageQuery 默认的"查全部"。 */
    private static final int DEFAULT_PAGE_SIZE = 20;

    private final NailStyleAssetMapper assetMapper;
    private final NailStyleAssetAuditMapper auditMapper;
    private final TenantFeatureGuard featureGuard;
    private final NailOperatorProvider operatorProvider;
    private final StyleImageValidator imageValidator;
    private final StyleAssetMediaStorage mediaStorage;
    private final ObjectMapper objectMapper;

    public TableDataInfo<NailStyleAssetVo> list(NailStyleAssetQuery query, PageQuery pageQuery) {
        String tenantId = requireCatalog();
        Page<NailStyleAsset> page = assetMapper.selectPage(
            NailPageQueries.withDefaultSize(pageQuery, DEFAULT_PAGE_SIZE).build(),
            Wrappers.<NailStyleAsset>lambdaQuery()
                .eq(NailStyleAsset::getTenantId, tenantId)
                .like(StringUtils.isNotBlank(query.getName()), NailStyleAsset::getName, query.getName())
                .eq(StringUtils.isNotBlank(query.getCategory()), NailStyleAsset::getCategory, query.getCategory())
                .eq(StringUtils.isNotBlank(query.getStyle()), NailStyleAsset::getStyle, query.getStyle())
                .eq(StringUtils.isNotBlank(query.getCopyrightStatus()), NailStyleAsset::getCopyrightStatus,
                    query.getCopyrightStatus())
                .eq(StringUtils.isNotBlank(query.getStatus()), NailStyleAsset::getStatus, query.getStatus())
                .orderByDesc(NailStyleAsset::getCreateTime)
                .orderByDesc(NailStyleAsset::getId));
        return TableDataInfo.build(page.convert(this::toVo));
    }

    public NailStyleAssetVo get(Long assetId) {
        String tenantId = requireCatalog();
        return toVo(requireAsset(tenantId, assetId));
    }

    @Transactional(rollbackFor = Exception.class)
    public NailStyleAssetVo upload(String requestId, NailStyleAssetUploadRequest request) {
        String tenantId = requireCatalog();
        String validRequestId = NailRequestIds.requireValid(requestId);
        ensureRequestUnused(tenantId, validRequestId, OP_CREATE);
        validateCopyright(request.getCopyrightStatus(), request.getAiUsable());

        byte[] fileBytes;
        try {
            fileBytes = request.getFile().getBytes();
        } catch (IOException failure) {
            throw new NailBusinessException(NailErrorCode.STYLE_ASSET_INPUT_INVALID, "无法读取上传文件");
        }
        ValidatedStyleImage image = imageValidator.validate(fileBytes, request.getFile().getContentType());
        Long assetId = IdWorker.getId();
        StoredStyleMedia stored;
        try {
            stored = mediaStorage.store(tenantId, assetId, image);
        } catch (RuntimeException failure) {
            throw new NailBusinessException(NailErrorCode.STYLE_ASSET_STORAGE_FAILED);
        }

        boolean rollbackCleanupRegistered = registerRollbackCleanup(stored);
        try {
            NailStyleAsset asset = new NailStyleAsset();
            asset.setId(assetId);
            asset.setTenantId(tenantId);
            asset.setSourceType("UPLOAD");
            asset.setObjectKey(stored.objectKey());
            asset.setThumbnailObjectKey(stored.thumbnailObjectKey());
            asset.setSha256(image.sha256());
            asset.setMimeType(image.mimeType());
            asset.setFileSize((long) image.originalBytes().length);
            asset.setWidth(image.width());
            asset.setHeight(image.height());
            asset.setSourceCreationTaskId("");
            asset.setDelFlag("0");
            applyMetadata(asset, request);
            assetMapper.insert(asset);
            insertAudit(tenantId, assetId, validRequestId, "", OP_CREATE, null, snapshot(asset));
            return toVo(asset);
        } catch (DuplicateKeyException conflict) {
            if (!rollbackCleanupRegistered) {
                cleanup(stored);
            }
            throw new NailBusinessException(NailErrorCode.REQUEST_ID_CONFLICT);
        } catch (RuntimeException failure) {
            if (!rollbackCleanupRegistered) {
                cleanup(stored);
            }
            throw failure;
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public NailStyleAssetVo update(Long assetId, String requestId, NailStyleAssetMetadataRequest request) {
        String tenantId = requireCatalog();
        String validRequestId = NailRequestIds.requireValid(requestId);
        ensureRequestUnused(tenantId, validRequestId, OP_UPDATE);
        validateCopyright(request.getCopyrightStatus(), request.getAiUsable());
        NailStyleAsset asset = requireAsset(tenantId, assetId);
        String before = snapshot(asset);
        applyMetadata(asset, request);
        try {
            assetMapper.updateById(asset);
            insertAudit(tenantId, assetId, validRequestId, "", OP_UPDATE, before, snapshot(asset));
        } catch (DuplicateKeyException conflict) {
            throw new NailBusinessException(NailErrorCode.REQUEST_ID_CONFLICT);
        }
        return toVo(asset);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long assetId, String requestId) {
        String tenantId = requireCatalog();
        String validRequestId = NailRequestIds.requireValid(requestId);
        ensureRequestUnused(tenantId, validRequestId, OP_DELETE);
        NailStyleAsset asset = requireAsset(tenantId, assetId);
        try {
            insertAudit(tenantId, assetId, validRequestId, "", OP_DELETE, snapshot(asset), null);
            assetMapper.delete(Wrappers.<NailStyleAsset>lambdaQuery()
                .eq(NailStyleAsset::getTenantId, tenantId)
                .eq(NailStyleAsset::getId, assetId));
        } catch (DuplicateKeyException conflict) {
            throw new NailBusinessException(NailErrorCode.REQUEST_ID_CONFLICT);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public NailStyleAssetVo adoptCreationResult(AdoptStyleAssetCommand command, ValidatedStyleImage image) {
        validateCopyright(command.copyrightStatus(), command.aiUsable());
        Long assetId = IdWorker.getId();
        StoredStyleMedia stored;
        try {
            stored = mediaStorage.store(command.tenantId(), assetId, image);
        } catch (RuntimeException failure) {
            throw new NailBusinessException(NailErrorCode.STYLE_ASSET_STORAGE_FAILED);
        }
        boolean rollbackCleanupRegistered = registerRollbackCleanup(stored);
        try {
            NailStyleAsset asset = new NailStyleAsset();
            asset.setId(assetId);
            asset.setTenantId(command.tenantId());
            asset.setName(command.name().trim());
            asset.setSourceType("AI_CREATION");
            asset.setObjectKey(stored.objectKey());
            asset.setThumbnailObjectKey(stored.thumbnailObjectKey());
            asset.setSha256(image.sha256());
            asset.setMimeType(image.mimeType());
            asset.setFileSize((long) image.originalBytes().length);
            asset.setWidth(image.width());
            asset.setHeight(image.height());
            asset.setCategory(clean(command.category()));
            asset.setStyle(clean(command.style()));
            asset.setColorFamily(clean(command.colorFamily()));
            asset.setNailShape(clean(command.nailShape()));
            asset.setCraft(clean(command.craft()));
            asset.setTagsJson(writeTags(normalizeTags(command.tags())));
            asset.setCopyrightStatus(command.copyrightStatus().trim().toUpperCase(Locale.ROOT));
            asset.setAiUsable(command.aiUsable());
            asset.setSourceCreationTaskId(String.valueOf(command.sourceTaskId()));
            asset.setSourceCreationResultId(command.sourceResultId());
            asset.setStatus(command.status().trim().toUpperCase(Locale.ROOT));
            asset.setDelFlag("0");
            assetMapper.insert(asset);
            insertAudit(command.tenantId(), assetId, command.requestId(), command.requestHash(),
                OP_ADOPT, null, snapshot(asset));
            return toVo(asset);
        } catch (DuplicateKeyException conflict) {
            if (!rollbackCleanupRegistered) {
                cleanup(stored);
            }
            throw new NailBusinessException(NailErrorCode.CREATION_RESULT_STATE_INVALID);
        } catch (RuntimeException failure) {
            if (!rollbackCleanupRegistered) {
                cleanup(stored);
            }
            throw failure;
        }
    }

    public NailStyleAssetVo getForTenant(String tenantId, Long assetId) {
        return toVo(requireAsset(tenantId, assetId));
    }

    public Map<Long, NailStyleAssetVo> getExistingForTenant(String tenantId, Collection<Long> assetIds) {
        if (assetIds == null || assetIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, NailStyleAssetVo> assets = new LinkedHashMap<>();
        assetMapper.selectList(Wrappers.<NailStyleAsset>lambdaQuery()
                .eq(NailStyleAsset::getTenantId, tenantId)
                .in(NailStyleAsset::getId, assetIds))
            .forEach(asset -> assets.put(asset.getId(), toVo(asset)));
        return Collections.unmodifiableMap(assets);
    }

    private NailStyleAsset requireAsset(String tenantId, Long assetId) {
        NailStyleAsset asset = assetMapper.selectOne(Wrappers.<NailStyleAsset>lambdaQuery()
            .eq(NailStyleAsset::getTenantId, tenantId)
            .eq(NailStyleAsset::getId, assetId)
            .last("limit 1"), false);
        if (asset == null) {
            throw new NailBusinessException(NailErrorCode.STYLE_ASSET_NOT_FOUND);
        }
        return asset;
    }

    private void ensureRequestUnused(String tenantId, String requestId, String operation) {
        Long count = auditMapper.selectCount(Wrappers.<NailStyleAssetAudit>lambdaQuery()
            .eq(NailStyleAssetAudit::getTenantId, tenantId)
            .eq(NailStyleAssetAudit::getRequestId, requestId)
            .eq(NailStyleAssetAudit::getOperation, operation));
        if (count != null && count > 0) {
            throw new NailBusinessException(NailErrorCode.REQUEST_ID_CONFLICT);
        }
    }

    private void insertAudit(String tenantId, Long assetId, String requestId, String requestHash, String operation,
                             String before, String after) {
        NailStyleAssetAudit audit = new NailStyleAssetAudit();
        audit.setTenantId(tenantId);
        audit.setAssetId(assetId);
        audit.setRequestId(requestId);
        audit.setRequestHash(requestHash);
        audit.setOperation(operation);
        audit.setOperatorId(operatorProvider.currentUserId());
        audit.setBeforeSnapshot(before);
        audit.setAfterSnapshot(after);
        audit.setFailureCode("");
        audit.setFailureReason("");
        auditMapper.insert(audit);
    }

    private void applyMetadata(NailStyleAsset target, NailStyleAssetMetadataRequest request) {
        target.setName(request.getName().trim());
        target.setCategory(clean(request.getCategory()));
        target.setStyle(clean(request.getStyle()));
        target.setColorFamily(clean(request.getColorFamily()));
        target.setNailShape(clean(request.getNailShape()));
        target.setCraft(clean(request.getCraft()));
        target.setTagsJson(writeTags(normalizeTags(request.getTags())));
        target.setCopyrightStatus(request.getCopyrightStatus().trim().toUpperCase(Locale.ROOT));
        target.setAiUsable(request.getAiUsable());
        target.setStatus(request.getStatus().trim().toUpperCase(Locale.ROOT));
    }

    private static void validateCopyright(String copyrightStatus, Boolean aiUsable) {
        if (Boolean.TRUE.equals(aiUsable)
            && !("ORIGINAL".equals(copyrightStatus) || "AUTHORIZED".equals(copyrightStatus))) {
            throw new NailBusinessException(NailErrorCode.STYLE_ASSET_COPYRIGHT_FORBIDDEN);
        }
    }

    private static List<String> normalizeTags(List<String> tags) {
        if (tags == null || tags.isEmpty()) {
            return List.of();
        }
        LinkedHashSet<String> normalized = new LinkedHashSet<>();
        for (String tag : tags) {
            if (tag == null || tag.isBlank()) {
                throw new NailBusinessException(NailErrorCode.STYLE_ASSET_INPUT_INVALID, "标签不能为空");
            }
            normalized.add(tag.trim());
        }
        if (normalized.size() > 30) {
            throw new NailBusinessException(NailErrorCode.STYLE_ASSET_INPUT_INVALID, "标签数量不能超过30个");
        }
        return List.copyOf(normalized);
    }

    private NailStyleAssetVo toVo(NailStyleAsset asset) {
        return NailStyleAssetVo.builder()
            .id(asset.getId()).name(asset.getName()).sourceType(asset.getSourceType())
            .previewUrl(resolveUrl(asset.getObjectKey())).thumbnailUrl(resolveUrl(asset.getThumbnailObjectKey()))
            .sha256(asset.getSha256()).mimeType(asset.getMimeType()).fileSize(asset.getFileSize())
            .width(asset.getWidth()).height(asset.getHeight()).category(asset.getCategory()).style(asset.getStyle())
            .colorFamily(asset.getColorFamily()).nailShape(asset.getNailShape()).craft(asset.getCraft())
            .tags(readTags(asset.getTagsJson())).copyrightStatus(asset.getCopyrightStatus())
            .aiUsable(asset.getAiUsable()).status(asset.getStatus())
            .createTime(asset.getCreateTime()).updateTime(asset.getUpdateTime()).build();
    }

    private String resolveUrl(String objectKey) {
        if (StringUtils.isBlank(objectKey)) {
            return "";
        }
        try {
            return mediaStorage.resolvePrivateUrl(objectKey);
        } catch (RuntimeException failure) {
            throw new NailBusinessException(NailErrorCode.STYLE_ASSET_STORAGE_FAILED);
        }
    }

    private String snapshot(NailStyleAsset asset) {
        try {
            return objectMapper.writeValueAsString(asset);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("Unable to serialize style asset audit snapshot", failure);
        }
    }

    private String writeTags(List<String> tags) {
        try {
            return objectMapper.writeValueAsString(tags);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("Unable to serialize style asset tags", failure);
        }
    }

    private List<String> readTags(String tagsJson) {
        if (StringUtils.isBlank(tagsJson)) {
            return List.of();
        }
        try {
            return objectMapper.readValue(tagsJson, new TypeReference<>() { });
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("Invalid tags stored for style asset", failure);
        }
    }

    private boolean registerRollbackCleanup(StoredStyleMedia stored) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return false;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != TransactionSynchronization.STATUS_COMMITTED) {
                    cleanup(stored);
                }
            }
        });
        return true;
    }

    private void cleanup(StoredStyleMedia stored) {
        deleteQuietly(stored.thumbnailObjectKey());
        deleteQuietly(stored.objectKey());
    }

    private void deleteQuietly(String objectKey) {
        try {
            mediaStorage.delete(objectKey);
        } catch (RuntimeException ignored) {
            // Cleanup is best-effort; object lifecycle rules handle any residual file.
        }
    }

    private String requireCatalog() {
        return featureGuard.requireFeature(NailConstants.FEATURE_CATALOG);
    }

    private static String clean(String value) {
        return StringUtils.defaultString(value).trim();
    }
}
