package org.ruoyi.nail.creation.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.nail.catalog.dto.AdoptStyleAssetCommand;
import org.ruoyi.nail.catalog.dto.NailStyleAssetVo;
import org.ruoyi.nail.catalog.media.StyleImageValidator;
import org.ruoyi.nail.catalog.media.ValidatedStyleImage;
import org.ruoyi.nail.catalog.service.StyleAssetService;
import org.ruoyi.nail.creation.domain.CreationResult;
import org.ruoyi.nail.creation.domain.enums.CreationResultReviewStatus;
import org.ruoyi.nail.creation.dto.AdoptCreationResultRequest;
import org.ruoyi.nail.creation.dto.CreationResultVo;
import org.ruoyi.nail.creation.lock.CreationResultLockExecutor;
import org.ruoyi.nail.creation.mapper.CreationResultMapper;
import org.ruoyi.nail.creation.media.CreationMediaStorage;
import org.ruoyi.nail.shared.NailConstants;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.request.NailRequestIds;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class CreationResultReviewService {
    private static final long MAX_ADOPTION_BYTES = 10L * 1024 * 1024;

    private final CreationResultMapper resultMapper;
    private final CreationMediaStorage creationMediaStorage;
    private final StyleImageValidator imageValidator;
    private final StyleAssetService styleAssetService;
    private final TenantFeatureGuard featureGuard;
    private final NailOperatorProvider operatorProvider;
    private final CreationResultLockExecutor lockExecutor;

    @Transactional(rollbackFor = Exception.class)
    public CreationResultVo reject(Long resultId, String requestId, String reason) {
        String tenantId = requireCreation();
        String validRequestId = NailRequestIds.requireValid(requestId);
        String cleanReason = reason.trim();
        String requestHash = CreationResultRequestHasher.reject(resultId, cleanReason);
        return lockExecutor.execute(lockKey(tenantId, resultId),
            () -> rejectLocked(tenantId, resultId, validRequestId, requestHash, cleanReason));
    }

    @Transactional(rollbackFor = Exception.class)
    public NailStyleAssetVo adopt(Long resultId, String requestId, AdoptCreationResultRequest request) {
        String tenantId = requireCreation();
        String validRequestId = NailRequestIds.requireValid(requestId);
        validateCopyright(request);
        String requestHash = CreationResultRequestHasher.adopt(resultId, request);
        return lockExecutor.execute(lockKey(tenantId, resultId),
            () -> adoptLocked(tenantId, resultId, validRequestId, requestHash, request));
    }

    private CreationResultVo rejectLocked(String tenantId, Long resultId, String requestId,
                                          String requestHash, String reason) {
        CreationResult repeated = findByReviewRequest(tenantId, requestId);
        if (repeated != null) {
            validateRepeated(repeated, resultId, CreationResultReviewStatus.REJECTED, requestHash);
            return toVo(repeated);
        }
        CreationResult result = requireResult(tenantId, resultId);
        if (CreationResultReviewStatus.REJECTED.name().equals(result.getReviewStatus())) {
            validateRepeated(result, resultId, CreationResultReviewStatus.REJECTED, requestHash);
            return toVo(result);
        }
        if (!CreationResultReviewStatus.PENDING.name().equals(result.getReviewStatus())) {
            throw new NailBusinessException(NailErrorCode.CREATION_RESULT_STATE_INVALID);
        }
        Date now = new Date();
        Long reviewerId = operatorProvider.currentUserId();
        if (resultMapper.rejectPending(tenantId, resultId, reason, reviewerId,
            requestId, requestHash, now) != 1) {
            throw new NailBusinessException(NailErrorCode.CREATION_RESULT_STATE_INVALID);
        }
        result.setReviewStatus(CreationResultReviewStatus.REJECTED.name());
        result.setReviewNote(reason);
        result.setReviewerId(reviewerId);
        result.setReviewTime(now);
        result.setReviewRequestId(requestId);
        result.setReviewRequestHash(requestHash);
        return toVo(result);
    }

    private NailStyleAssetVo adoptLocked(String tenantId, Long resultId, String requestId,
                                         String requestHash, AdoptCreationResultRequest request) {
        CreationResult repeated = findByReviewRequest(tenantId, requestId);
        if (repeated != null) {
            validateRepeated(repeated, resultId, CreationResultReviewStatus.ADOPTED, requestHash);
            return styleAssetService.getForTenant(tenantId, repeated.getAdoptedStyleAssetId());
        }
        CreationResult result = requireResult(tenantId, resultId);
        if (CreationResultReviewStatus.ADOPTED.name().equals(result.getReviewStatus())) {
            validateRepeated(result, resultId, CreationResultReviewStatus.ADOPTED, requestHash);
            return styleAssetService.getForTenant(tenantId, result.getAdoptedStyleAssetId());
        }
        if (!CreationResultReviewStatus.PENDING.name().equals(result.getReviewStatus())) {
            throw new NailBusinessException(NailErrorCode.CREATION_RESULT_STATE_INVALID);
        }

        byte[] bytes;
        try {
            bytes = creationMediaStorage.readResult(result.getObjectKey(), MAX_ADOPTION_BYTES);
        } catch (RuntimeException failure) {
            throw new NailBusinessException(NailErrorCode.CREATION_RESULT_STORAGE_FAILED);
        }
        ValidatedStyleImage image = imageValidator.validate(bytes, result.getMimeType());
        validateIntegrity(result, image);
        AdoptStyleAssetCommand command = new AdoptStyleAssetCommand(tenantId, result.getTaskId(), resultId,
            requestId, requestHash, request.getName(), request.getCategory(), request.getStyle(),
            request.getColorFamily(), request.getNailShape(), request.getCraft(), request.getTags(),
            request.getCopyrightStatus(), request.getAiUsable(), request.getStatus());
        NailStyleAssetVo asset = styleAssetService.adoptCreationResult(command, image);
        Date now = new Date();
        Long reviewerId = operatorProvider.currentUserId();
        if (resultMapper.adoptPending(tenantId, resultId, asset.getId(), clean(request.getReviewNote()),
            reviewerId, requestId, requestHash, now) != 1) {
            throw new NailBusinessException(NailErrorCode.CREATION_RESULT_STATE_INVALID);
        }
        return asset;
    }

    private CreationResult requireResult(String tenantId, Long resultId) {
        CreationResult result = resultMapper.selectOne(Wrappers.<CreationResult>lambdaQuery()
            .eq(CreationResult::getTenantId, tenantId)
            .eq(CreationResult::getId, resultId)
            .last("limit 1"), false);
        if (result == null) {
            throw new NailBusinessException(NailErrorCode.CREATION_RESULT_NOT_FOUND);
        }
        return result;
    }

    private CreationResult findByReviewRequest(String tenantId, String requestId) {
        return resultMapper.selectOne(Wrappers.<CreationResult>lambdaQuery()
            .eq(CreationResult::getTenantId, tenantId)
            .eq(CreationResult::getReviewRequestId, requestId)
            .last("limit 1"), false);
    }

    private void validateRepeated(CreationResult result, Long resultId,
                                  CreationResultReviewStatus expected, String requestHash) {
        if (!resultId.equals(result.getId()) || !expected.name().equals(result.getReviewStatus())
            || !requestHash.equals(result.getReviewRequestHash())) {
            throw new NailBusinessException(NailErrorCode.CREATION_RESULT_REQUEST_CONFLICT);
        }
        if (expected == CreationResultReviewStatus.ADOPTED && result.getAdoptedStyleAssetId() == null) {
            throw new IllegalStateException("Adopted creation result is missing its style asset");
        }
    }

    private static void validateIntegrity(CreationResult result, ValidatedStyleImage image) {
        boolean valid = image.sha256().equalsIgnoreCase(result.getSha256())
            && Long.valueOf(image.originalBytes().length).equals(result.getFileSize())
            && Integer.valueOf(image.width()).equals(result.getWidth())
            && Integer.valueOf(image.height()).equals(result.getHeight());
        if (!valid) {
            throw new NailBusinessException(NailErrorCode.CREATION_RESULT_INTEGRITY_FAILED);
        }
    }

    private static void validateCopyright(AdoptCreationResultRequest request) {
        if (Boolean.TRUE.equals(request.getAiUsable())
            && !("ORIGINAL".equals(request.getCopyrightStatus())
            || "AUTHORIZED".equals(request.getCopyrightStatus()))) {
            throw new NailBusinessException(NailErrorCode.STYLE_ASSET_COPYRIGHT_FORBIDDEN);
        }
    }

    private CreationResultVo toVo(CreationResult result) {
        String previewUrl = null;
        try {
            previewUrl = creationMediaStorage.resolvePreviewUrl(result.getObjectKey());
        } catch (RuntimeException failure) {
            log.warn("Unable to resolve creation preview URL, resultId={}", result.getId());
        }
        return CreationResultVo.builder()
            .id(result.getId()).previewUrl(previewUrl).mimeType(result.getMimeType())
            .fileSize(result.getFileSize()).width(result.getWidth()).height(result.getHeight())
            .score(result.getScore()).reviewStatus(result.getReviewStatus()).reviewNote(result.getReviewNote())
            .reviewerId(result.getReviewerId()).reviewTime(result.getReviewTime())
            .adoptedStyleAssetId(result.getAdoptedStyleAssetId()).sort(result.getSort())
            .createTime(result.getCreateTime()).build();
    }

    private String requireCreation() {
        return featureGuard.requireFeature(NailConstants.FEATURE_CREATION);
    }

    private static String lockKey(String tenantId, Long resultId) {
        return "nail:creation:result:" + tenantId + ":" + resultId;
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }
}

