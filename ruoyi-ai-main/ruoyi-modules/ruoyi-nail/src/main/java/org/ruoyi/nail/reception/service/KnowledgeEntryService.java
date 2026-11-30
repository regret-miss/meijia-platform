package org.ruoyi.nail.reception.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.utils.StringUtils;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.domain.NailKnowledgeEntry;
import org.ruoyi.nail.reception.domain.NailKnowledgeGovernanceTransition;
import org.ruoyi.nail.reception.domain.KnowledgeStatus;
import org.ruoyi.nail.reception.dto.KnowledgeEntryQuery;
import org.ruoyi.nail.reception.dto.KnowledgeEntryRequest;
import org.ruoyi.nail.reception.dto.KnowledgeEntryVo;
import org.ruoyi.nail.reception.mapper.NailKnowledgeEntryMapper;
import org.ruoyi.nail.reception.rag.KnowledgeEvidenceCache;
import org.ruoyi.nail.reception.rag.KnowledgeIndexDispatcher;
import org.ruoyi.nail.shared.NailConstants;
import org.ruoyi.nail.shared.NailPageQueries;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.request.NailRequestIds;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Date;

@Service
@RequiredArgsConstructor
public class KnowledgeEntryService {
    private static final String RESOURCE_TYPE = "ENTRY";

    /** 列表缺省页大小兜底：pageSize 缺省时回落 20 条（与前端分页默认一致），避免 PageQuery 默认的"查全部"。 */
    private static final int DEFAULT_PAGE_SIZE = 20;

    private final NailKnowledgeEntryMapper entryMapper;
    private final TenantFeatureGuard featureGuard;
    private final KnowledgeIndexDispatcher indexDispatcher;
    private final ReceptionProperties properties;
    private final NailOperatorProvider operatorProvider;
    private final KnowledgeOperationJournal operationJournal;
    private final KnowledgeEvidenceCache evidenceCache;

    public TableDataInfo<KnowledgeEntryVo> list(KnowledgeEntryQuery query, PageQuery pageQuery) {
        String tenantId = requireReception();
        Page<NailKnowledgeEntry> page = entryMapper.selectPage(
            NailPageQueries.withDefaultSize(pageQuery, DEFAULT_PAGE_SIZE).build(),
            Wrappers.<NailKnowledgeEntry>lambdaQuery()
                .eq(NailKnowledgeEntry::getTenantId, tenantId)
                .like(StringUtils.isNotBlank(query.getTitle()), NailKnowledgeEntry::getTitle, query.getTitle())
                .eq(StringUtils.isNotBlank(query.getEntryType()), NailKnowledgeEntry::getEntryType, query.getEntryType())
                .eq(StringUtils.isNotBlank(query.getStatus()), NailKnowledgeEntry::getStatus, query.getStatus())
                .eq(StringUtils.isNotBlank(query.getVectorStatus()), NailKnowledgeEntry::getVectorStatus,
                    query.getVectorStatus())
                .orderByDesc(NailKnowledgeEntry::getUpdateTime));
        return TableDataInfo.build(page.convert(KnowledgeEntryService::toVo));
    }

    public KnowledgeEntryVo get(Long entryId) {
        return toVo(requireEntry(requireReception(), entryId));
    }

    @Transactional(rollbackFor = Exception.class)
    public KnowledgeEntryVo create(String requestId, KnowledgeEntryRequest request) {
        String tenantId = requireReception();
        String validRequestId = NailRequestIds.requireValid(requestId);
        String requestHash = requestHash("CREATE", request);
        NailKnowledgeGovernanceTransition replay = operationJournal.find(tenantId, validRequestId);
        if (replay != null) {
            operationJournal.requireReplay(replay, RESOURCE_TYPE, replay.getResourceId(), "CREATE", requestHash);
            return toVo(requireEntry(tenantId, replay.getResourceId()));
        }
        NailKnowledgeEntry existing = findByRequest(tenantId, validRequestId);
        if (existing != null) {
            return idempotent(existing, requestHash);
        }
        NailKnowledgeEntry entry = new NailKnowledgeEntry();
        entry.setTenantId(tenantId);
        entry.setRequestId(validRequestId);
        entry.setRequestHash(requestHash);
        apply(entry, request);
        entry.setVectorStatus("NOT_INDEXED");
        entry.setEmbeddingModel("");
        entry.setVersion(1);
        entry.setStatus(KnowledgeStatus.DRAFT);
        entry.setOwnerId(operatorProvider.currentUserId());
        entry.setRevokeReason("");
        entry.setDelFlag("0");
        try {
            entryMapper.insert(entry);
        } catch (DuplicateKeyException conflict) {
            NailKnowledgeEntry raced = findByRequest(tenantId, validRequestId);
            if (raced != null) {
                return idempotent(raced, requestHash);
            }
            throw conflict;
        }
        operationJournal.record(tenantId, RESOURCE_TYPE, entry.getId(), validRequestId, requestHash,
            "CREATE", "NONE", KnowledgeStatus.DRAFT, entry.getVersion(), "创建知识草稿");
        return toVo(entry);
    }

    @Transactional(rollbackFor = Exception.class)
    public KnowledgeEntryVo update(Long entryId, String requestId, KnowledgeEntryRequest request) {
        String tenantId = requireReception();
        String validRequestId = NailRequestIds.requireValid(requestId);
        String requestHash = requestHash("UPDATE:" + entryId, request);
        NailKnowledgeGovernanceTransition replay = operationJournal.find(tenantId, validRequestId);
        if (replay != null) {
            operationJournal.requireReplay(replay, RESOURCE_TYPE, entryId, "UPDATE", requestHash);
            return toVo(requireEntry(tenantId, entryId));
        }
        NailKnowledgeEntry entry = requireEntry(tenantId, entryId);
        requireManualEntry(entry);
        String previousStatus = entry.getStatus();
        int previousVersion = entry.getVersion();
        apply(entry, request);
        entry.setVersion(previousVersion + 1);
        entry.setStatus(KnowledgeStatus.DRAFT);
        entry.setVectorStatus("NOT_INDEXED");
        entry.setReviewerId(null);
        entry.setSubmittedTime(null);
        entry.setApprovedTime(null);
        entry.setEffectiveTime(null);
        entry.setExpiresTime(null);
        entry.setRevokeReason("");
        entry.setIndexedTime(null);
        int changed = entryMapper.update(entry, Wrappers.<NailKnowledgeEntry>lambdaUpdate()
            .eq(NailKnowledgeEntry::getTenantId, tenantId)
            .eq(NailKnowledgeEntry::getId, entryId)
            .eq(NailKnowledgeEntry::getVersion, previousVersion));
        if (changed != 1) {
            throw new NailBusinessException(NailErrorCode.KNOWLEDGE_STATE_INVALID,
                "知识条目已被其他操作更新");
        }
        operationJournal.record(tenantId, RESOURCE_TYPE, entryId, validRequestId, requestHash,
            "UPDATE", previousStatus, KnowledgeStatus.DRAFT, entry.getVersion(), "修改知识后重新审核");
        removeAfterCommit(tenantId, entry);
        return toVo(entry);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long entryId, String requestId, String reason) {
        String tenantId = requireReception();
        String validRequestId = NailRequestIds.requireValid(requestId);
        String normalizedReason = normalizeReason(reason);
        String requestHash = ReceptionHashes.sha256("DELETE", RESOURCE_TYPE, String.valueOf(entryId),
            normalizedReason);
        NailKnowledgeGovernanceTransition replay = operationJournal.find(tenantId, validRequestId);
        if (replay != null) {
            operationJournal.requireReplay(replay, RESOURCE_TYPE, entryId, "DELETE", requestHash);
            return;
        }
        NailKnowledgeEntry entry = requireEntry(tenantId, entryId);
        requireManualEntry(entry);
        operationJournal.record(tenantId, RESOURCE_TYPE, entryId, validRequestId, requestHash,
            "DELETE", entry.getStatus(), "DELETED", entry.getVersion(), normalizedReason);
        entryMapper.delete(Wrappers.<NailKnowledgeEntry>lambdaQuery()
            .eq(NailKnowledgeEntry::getTenantId, tenantId).eq(NailKnowledgeEntry::getId, entry.getId()));
        removeAfterCommit(tenantId, entry);
    }

    private void dispatchAfterCommit(String tenantId, Long entryId) {
        if (!properties.getRedis().isEnabled()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                indexDispatcher.dispatch(tenantId, entryId);
            }
        });
    }

    private void removeAfterCommit(String tenantId, NailKnowledgeEntry entry) {
        if (!properties.getRedis().isEnabled()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                indexDispatcher.remove(tenantId, entry.getId(), entry.getIndexedVersion(), entry.getVersion());
                evidenceCache.invalidate(tenantId);
            }
        });
    }

    private NailKnowledgeEntry requireEntry(String tenantId, Long entryId) {
        NailKnowledgeEntry entry = entryMapper.selectOne(Wrappers.<NailKnowledgeEntry>lambdaQuery()
            .eq(NailKnowledgeEntry::getTenantId, tenantId).eq(NailKnowledgeEntry::getId, entryId)
            .last("limit 1"), false);
        if (entry == null) {
            throw new NailBusinessException(NailErrorCode.KNOWLEDGE_ENTRY_NOT_FOUND);
        }
        return entry;
    }

    private NailKnowledgeEntry findByRequest(String tenantId, String requestId) {
        return entryMapper.selectOne(Wrappers.<NailKnowledgeEntry>lambdaQuery()
            .eq(NailKnowledgeEntry::getTenantId, tenantId).eq(NailKnowledgeEntry::getRequestId, requestId)
            .last("limit 1"), false);
    }

    private static KnowledgeEntryVo idempotent(NailKnowledgeEntry entry, String requestHash) {
        if (!requestHash.equals(entry.getRequestHash())) {
            throw new NailBusinessException(NailErrorCode.KNOWLEDGE_REQUEST_CONFLICT);
        }
        return toVo(entry);
    }

    private static void apply(NailKnowledgeEntry entry, KnowledgeEntryRequest request) {
        entry.setTitle(request.getTitle().trim());
        entry.setEntryType(request.getEntryType());
        entry.setContent(request.getContent().trim());
        entry.setTagsJson(StringUtils.isBlank(request.getTagsJson()) ? "[]" : request.getTagsJson().trim());
    }

    private static String requestHash(String action, KnowledgeEntryRequest request) {
        return ReceptionHashes.sha256(action, request.getTitle(), request.getEntryType(), request.getContent(),
            request.getTagsJson(), request.getStatus());
    }

    private static String normalizeReason(String reason) {
        String value = reason == null ? "" : reason.trim();
        if (value.isEmpty() || value.length() > 500) {
            throw new NailBusinessException(NailErrorCode.KNOWLEDGE_INPUT_INVALID, "删除原因不能为空且不能超过500字");
        }
        return value;
    }

    private static KnowledgeEntryVo toVo(NailKnowledgeEntry entry) {
        return KnowledgeEntryVo.builder().id(entry.getId()).title(entry.getTitle())
            .entryType(entry.getEntryType()).content(entry.getContent()).tagsJson(entry.getTagsJson())
            .documentId(entry.getDocumentId()).chunkIndex(entry.getChunkIndex()).chunkCount(entry.getChunkCount())
            .sourceName(entry.getSourceName())
            .vectorStatus(entry.getVectorStatus()).embeddingModel(entry.getEmbeddingModel())
            .embeddingDimension(entry.getEmbeddingDimension()).indexedVersion(entry.getIndexedVersion())
            .indexedTime(entry.getIndexedTime()).version(entry.getVersion()).status(entry.getStatus())
            .ownerId(entry.getOwnerId()).reviewerId(entry.getReviewerId())
            .submittedTime(entry.getSubmittedTime()).approvedTime(entry.getApprovedTime())
            .effectiveTime(entry.getEffectiveTime()).expiresTime(entry.getExpiresTime())
            .revokeReason(entry.getRevokeReason())
            .createTime(entry.getCreateTime()).updateTime(entry.getUpdateTime()).build();
    }

    private static void requireManualEntry(NailKnowledgeEntry entry) {
        if (entry.getDocumentId() != null) {
            throw new NailBusinessException(NailErrorCode.KNOWLEDGE_DOCUMENT_INVALID,
                "文档生成的知识块请通过源文档统一管理");
        }
    }

    private String requireReception() {
        return featureGuard.requireFeature(NailConstants.FEATURE_RECEPTION);
    }
}
