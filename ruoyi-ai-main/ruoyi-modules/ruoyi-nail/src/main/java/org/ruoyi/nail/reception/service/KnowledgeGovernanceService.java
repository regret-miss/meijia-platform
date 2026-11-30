package org.ruoyi.nail.reception.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.domain.KnowledgeStatus;
import org.ruoyi.nail.reception.domain.NailKnowledgeDocument;
import org.ruoyi.nail.reception.domain.NailKnowledgeEntry;
import org.ruoyi.nail.reception.domain.NailKnowledgeGovernanceTransition;
import org.ruoyi.nail.reception.dto.KnowledgeDocumentVo;
import org.ruoyi.nail.reception.dto.KnowledgeEntryVo;
import org.ruoyi.nail.reception.dto.KnowledgeStateRequest;
import org.ruoyi.nail.reception.mapper.NailKnowledgeDocumentMapper;
import org.ruoyi.nail.reception.mapper.NailKnowledgeEntryMapper;
import org.ruoyi.nail.reception.mapper.NailKnowledgeGovernanceTransitionMapper;
import org.ruoyi.nail.reception.observability.ReceptionMetrics;
import org.ruoyi.nail.reception.rag.KnowledgeEvidenceCache;
import org.ruoyi.nail.reception.rag.KnowledgeIndexDispatcher;
import org.ruoyi.nail.shared.NailConstants;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.request.NailRequestIds;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Date;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class KnowledgeGovernanceService {
    private static final String ENTRY = "ENTRY";
    private static final String DOCUMENT = "DOCUMENT";

    private final NailKnowledgeEntryMapper entryMapper;
    private final NailKnowledgeDocumentMapper documentMapper;
    private final NailKnowledgeGovernanceTransitionMapper transitionMapper;
    private final KnowledgeIndexDispatcher indexDispatcher;
    private final KnowledgeEvidenceCache evidenceCache;
    private final ReceptionProperties properties;
    private final TenantFeatureGuard featureGuard;
    private final NailOperatorProvider operatorProvider;
    private final ReceptionMetrics metrics;

    @Transactional(rollbackFor = Exception.class)
    public KnowledgeEntryVo submitEntry(Long entryId, String requestId, KnowledgeStateRequest request) {
        return transitionEntry(entryId, requestId, request, "SUBMIT_REVIEW",
            KnowledgeStatus.DRAFT, KnowledgeStatus.PENDING_REVIEW);
    }

    @Transactional(rollbackFor = Exception.class)
    public KnowledgeEntryVo approveEntry(Long entryId, String requestId, KnowledgeStateRequest request) {
        requireFutureExpiry(request.expiresTime());
        return transitionEntry(entryId, requestId, request, "APPROVE",
            KnowledgeStatus.PENDING_REVIEW, KnowledgeStatus.ACTIVE);
    }

    @Transactional(rollbackFor = Exception.class)
    public KnowledgeEntryVo revokeEntry(Long entryId, String requestId, KnowledgeStateRequest request) {
        return transitionEntry(entryId, requestId, request, "REVOKE",
            KnowledgeStatus.ACTIVE, KnowledgeStatus.REVOKED);
    }

    @Transactional(rollbackFor = Exception.class)
    public KnowledgeEntryVo reindexEntry(Long entryId, String requestId, KnowledgeStateRequest request) {
        return transitionEntry(entryId, requestId, request, "REINDEX",
            KnowledgeStatus.ACTIVE, KnowledgeStatus.ACTIVE);
    }

    @Transactional(rollbackFor = Exception.class)
    public KnowledgeDocumentVo submitDocument(Long documentId, String requestId, KnowledgeStateRequest request) {
        return transitionDocument(documentId, requestId, request, "SUBMIT_REVIEW",
            KnowledgeStatus.DRAFT, KnowledgeStatus.PENDING_REVIEW);
    }

    @Transactional(rollbackFor = Exception.class)
    public KnowledgeDocumentVo approveDocument(Long documentId, String requestId, KnowledgeStateRequest request) {
        requireFutureExpiry(request.expiresTime());
        return transitionDocument(documentId, requestId, request, "APPROVE",
            KnowledgeStatus.PENDING_REVIEW, KnowledgeStatus.ACTIVE);
    }

    @Transactional(rollbackFor = Exception.class)
    public KnowledgeDocumentVo revokeDocument(Long documentId, String requestId, KnowledgeStateRequest request) {
        return transitionDocument(documentId, requestId, request, "REVOKE",
            KnowledgeStatus.ACTIVE, KnowledgeStatus.REVOKED);
    }

    @Transactional(rollbackFor = Exception.class)
    public KnowledgeDocumentVo reindexDocument(Long documentId, String requestId, KnowledgeStateRequest request) {
        return transitionDocument(documentId, requestId, request, "REINDEX",
            KnowledgeStatus.ACTIVE, KnowledgeStatus.ACTIVE);
    }

    @Transactional(rollbackFor = Exception.class)
    public int expireDue(Date now, int limit) {
        int count = expireDocuments(now, limit);
        count += expireManualEntries(now, Math.max(1, limit - count));
        return count;
    }

    private KnowledgeEntryVo transitionEntry(Long entryId, String requestId, KnowledgeStateRequest request,
                                              String action, String expected, String target) {
        String tenantId = requireReception();
        String validRequestId = NailRequestIds.requireValid(requestId);
        String reason = request.reason().trim();
        String requestHash = transitionHash(ENTRY, entryId, action, reason, request.expiresTime());
        NailKnowledgeGovernanceTransition replay = findTransition(tenantId, validRequestId);
        if (replay != null) {
            validateReplay(replay, ENTRY, entryId, action, requestHash);
            return entryVo(requireEntry(tenantId, entryId));
        }
        NailKnowledgeEntry entry = requireEntry(tenantId, entryId);
        if (!expected.equals(entry.getStatus())) {
            throw stateInvalid("知识条目当前状态不允许" + action);
        }
        Date now = new Date();
        int nextVersion = entry.getVersion() + 1;
        var update = Wrappers.<NailKnowledgeEntry>lambdaUpdate()
            .eq(NailKnowledgeEntry::getTenantId, tenantId).eq(NailKnowledgeEntry::getId, entryId)
            .eq(NailKnowledgeEntry::getStatus, expected).eq(NailKnowledgeEntry::getVersion, entry.getVersion())
            .set(NailKnowledgeEntry::getStatus, target).set(NailKnowledgeEntry::getVersion, nextVersion)
            .set(NailKnowledgeEntry::getUpdateTime, now);
        Long reviewerId = null;
        if ("SUBMIT_REVIEW".equals(action)) {
            update.set(NailKnowledgeEntry::getSubmittedTime, now)
                .set(NailKnowledgeEntry::getVectorStatus, "NOT_INDEXED");
        } else if ("APPROVE".equals(action)) {
            reviewerId = operatorProvider.currentUserId();
            update.set(NailKnowledgeEntry::getReviewerId, reviewerId)
                .set(NailKnowledgeEntry::getApprovedTime, now)
                .set(NailKnowledgeEntry::getEffectiveTime, now)
                .set(NailKnowledgeEntry::getExpiresTime, request.expiresTime())
                .set(NailKnowledgeEntry::getRevokeReason, "")
                .set(NailKnowledgeEntry::getVectorStatus, "PENDING");
        } else if ("REVOKE".equals(action)) {
            update.set(NailKnowledgeEntry::getRevokeReason, reason)
                .set(NailKnowledgeEntry::getVectorStatus, "NOT_INDEXED");
        } else if ("REINDEX".equals(action)) {
            update.set(NailKnowledgeEntry::getVectorStatus, "PENDING")
                .set(NailKnowledgeEntry::getIndexedTime, null);
        }
        if (entryMapper.update(null, update) != 1) {
            throw stateInvalid("知识条目已被其他操作更新");
        }
        recordTransition(tenantId, ENTRY, entryId, validRequestId, requestHash, action, expected, target,
            nextVersion, reviewerId, request.expiresTime(), reason, operatorProvider.currentUserId());
        scheduleEntrySideEffect(tenantId, entry, action);
        metrics.event("knowledge_" + action.toLowerCase(), tenantId);
        return entryVo(requireEntry(tenantId, entryId));
    }

    private KnowledgeDocumentVo transitionDocument(Long documentId, String requestId,
                                                    KnowledgeStateRequest request, String action,
                                                    String expected, String target) {
        String tenantId = requireReception();
        String validRequestId = NailRequestIds.requireValid(requestId);
        String reason = request.reason().trim();
        String requestHash = transitionHash(DOCUMENT, documentId, action, reason, request.expiresTime());
        NailKnowledgeGovernanceTransition replay = findTransition(tenantId, validRequestId);
        if (replay != null) {
            validateReplay(replay, DOCUMENT, documentId, action, requestHash);
            return documentVo(requireDocument(tenantId, documentId));
        }
        NailKnowledgeDocument document = requireDocument(tenantId, documentId);
        if (!expected.equals(document.getStatus())) {
            throw stateInvalid("知识文档当前状态不允许" + action);
        }
        List<NailKnowledgeEntry> entries = documentEntries(tenantId, documentId);
        Date now = new Date();
        int nextVersion = document.getVersion() + 1;
        var documentUpdate = Wrappers.<NailKnowledgeDocument>lambdaUpdate()
            .eq(NailKnowledgeDocument::getTenantId, tenantId).eq(NailKnowledgeDocument::getId, documentId)
            .eq(NailKnowledgeDocument::getStatus, expected)
            .eq(NailKnowledgeDocument::getVersion, document.getVersion())
            .set(NailKnowledgeDocument::getStatus, target)
            .set(NailKnowledgeDocument::getVersion, nextVersion)
            .set(NailKnowledgeDocument::getUpdateTime, now);
        Long reviewerId = null;
        if ("SUBMIT_REVIEW".equals(action)) {
            documentUpdate.set(NailKnowledgeDocument::getSubmittedTime, now);
        } else if ("APPROVE".equals(action)) {
            reviewerId = operatorProvider.currentUserId();
            documentUpdate.set(NailKnowledgeDocument::getReviewerId, reviewerId)
                .set(NailKnowledgeDocument::getApprovedTime, now)
                .set(NailKnowledgeDocument::getEffectiveTime, now)
                .set(NailKnowledgeDocument::getExpiresTime, request.expiresTime())
                .set(NailKnowledgeDocument::getRevokeReason, "");
        } else if ("REVOKE".equals(action)) {
            documentUpdate.set(NailKnowledgeDocument::getRevokeReason, reason);
        }
        if (documentMapper.update(null, documentUpdate) != 1) {
            throw stateInvalid("知识文档已被其他操作更新");
        }
        updateDocumentEntries(tenantId, documentId, expected, target, action, reviewerId,
            request.expiresTime(), reason, now);
        recordTransition(tenantId, DOCUMENT, documentId, validRequestId, requestHash, action, expected,
            target, nextVersion, reviewerId, request.expiresTime(), reason, operatorProvider.currentUserId());
        scheduleDocumentSideEffect(tenantId, entries, action);
        metrics.event("knowledge_document_" + action.toLowerCase(), tenantId);
        return documentVo(requireDocument(tenantId, documentId));
    }

    private void updateDocumentEntries(String tenantId, Long documentId, String expected, String target,
                                       String action, Long reviewerId, Date expiresTime, String reason, Date now) {
        var update = Wrappers.<NailKnowledgeEntry>lambdaUpdate()
            .eq(NailKnowledgeEntry::getTenantId, tenantId).eq(NailKnowledgeEntry::getDocumentId, documentId)
            .eq(NailKnowledgeEntry::getStatus, expected).set(NailKnowledgeEntry::getStatus, target)
            .setSql("version = version + 1").set(NailKnowledgeEntry::getUpdateTime, now);
        if ("SUBMIT_REVIEW".equals(action)) {
            update.set(NailKnowledgeEntry::getSubmittedTime, now)
                .set(NailKnowledgeEntry::getVectorStatus, "NOT_INDEXED");
        } else if ("APPROVE".equals(action)) {
            update.set(NailKnowledgeEntry::getReviewerId, reviewerId)
                .set(NailKnowledgeEntry::getApprovedTime, now)
                .set(NailKnowledgeEntry::getEffectiveTime, now)
                .set(NailKnowledgeEntry::getExpiresTime, expiresTime)
                .set(NailKnowledgeEntry::getRevokeReason, "")
                .set(NailKnowledgeEntry::getVectorStatus, "PENDING");
        } else if ("REVOKE".equals(action)) {
            update.set(NailKnowledgeEntry::getRevokeReason, reason)
                .set(NailKnowledgeEntry::getVectorStatus, "NOT_INDEXED");
        } else if ("REINDEX".equals(action)) {
            update.set(NailKnowledgeEntry::getVectorStatus, "PENDING")
                .set(NailKnowledgeEntry::getIndexedTime, null);
        }
        int changed = entryMapper.update(null, update);
        if (changed == 0) {
            throw stateInvalid("知识文档没有可治理的知识块");
        }
    }

    private int expireDocuments(Date now, int limit) {
        int count = 0;
        for (NailKnowledgeDocument document : documentMapper.selectExpired(now, limit)) {
            if (TenantHelper.dynamic(document.getTenantId(), () -> expireDocument(document, now))) {
                count++;
            }
        }
        return count;
    }

    private int expireManualEntries(Date now, int limit) {
        int count = 0;
        for (NailKnowledgeEntry entry : entryMapper.selectExpiredManualEntries(now, limit)) {
            if (TenantHelper.dynamic(entry.getTenantId(), () -> expireManualEntry(entry, now))) {
                count++;
            }
        }
        return count;
    }

    private boolean expireDocument(NailKnowledgeDocument document, Date now) {
        List<NailKnowledgeEntry> entries = documentEntries(document.getTenantId(), document.getId());
        if (documentMapper.expireDocument(document.getTenantId(), document.getId(), document.getVersion(), now)
            != 1) {
            return false;
        }
        entryMapper.update(null, Wrappers.<NailKnowledgeEntry>lambdaUpdate()
            .eq(NailKnowledgeEntry::getTenantId, document.getTenantId())
            .eq(NailKnowledgeEntry::getDocumentId, document.getId())
            .eq(NailKnowledgeEntry::getStatus, KnowledgeStatus.ACTIVE)
            .set(NailKnowledgeEntry::getStatus, KnowledgeStatus.EXPIRED)
            .set(NailKnowledgeEntry::getVectorStatus, "NOT_INDEXED")
            .set(NailKnowledgeEntry::getRevokeReason, "知识有效期已结束")
            .setSql("version = version + 1").set(NailKnowledgeEntry::getUpdateTime, now));
        recordTransition(document.getTenantId(), DOCUMENT, document.getId(),
            ReceptionHashes.stableRequestId("knowledge-expire", document.getTenantId(), DOCUMENT,
                String.valueOf(document.getId()), String.valueOf(document.getVersion())),
            ReceptionHashes.sha256("EXPIRE", DOCUMENT, String.valueOf(document.getId()),
                String.valueOf(document.getVersion())), "EXPIRE", KnowledgeStatus.ACTIVE,
            KnowledgeStatus.EXPIRED, document.getVersion() + 1, null, document.getExpiresTime(),
            "知识有效期已结束", null);
        scheduleDocumentSideEffect(document.getTenantId(), entries, "REVOKE");
        metrics.event("knowledge_document_expired", document.getTenantId());
        return true;
    }

    private boolean expireManualEntry(NailKnowledgeEntry entry, Date now) {
        if (entryMapper.expireEntry(entry.getTenantId(), entry.getId(), entry.getVersion(), now) != 1) {
            return false;
        }
        recordTransition(entry.getTenantId(), ENTRY, entry.getId(),
            ReceptionHashes.stableRequestId("knowledge-expire", entry.getTenantId(), ENTRY,
                String.valueOf(entry.getId()), String.valueOf(entry.getVersion())),
            ReceptionHashes.sha256("EXPIRE", ENTRY, String.valueOf(entry.getId()),
                String.valueOf(entry.getVersion())), "EXPIRE", KnowledgeStatus.ACTIVE,
            KnowledgeStatus.EXPIRED, entry.getVersion() + 1, null, entry.getExpiresTime(),
            "知识有效期已结束", null);
        scheduleEntrySideEffect(entry.getTenantId(), entry, "REVOKE");
        metrics.event("knowledge_entry_expired", entry.getTenantId());
        return true;
    }

    private void scheduleEntrySideEffect(String tenantId, NailKnowledgeEntry entry, String action) {
        if (!properties.getRedis().isEnabled()) {
            return;
        }
        if ("APPROVE".equals(action) || "REINDEX".equals(action)) {
            afterCommit(() -> {
                indexDispatcher.dispatch(tenantId, entry.getId());
                evidenceCache.invalidate(tenantId);
            });
        } else if ("REVOKE".equals(action)) {
            afterCommit(() -> {
                indexDispatcher.remove(tenantId, entry.getId(), entry.getIndexedVersion(),
                    entry.getVersion());
                evidenceCache.invalidate(tenantId);
            });
        }
    }

    private void scheduleDocumentSideEffect(String tenantId, List<NailKnowledgeEntry> entries, String action) {
        if (!properties.getRedis().isEnabled()) {
            return;
        }
        if ("APPROVE".equals(action) || "REINDEX".equals(action)) {
            afterCommit(() -> {
                entries.forEach(entry -> indexDispatcher.dispatch(tenantId, entry.getId()));
                evidenceCache.invalidate(tenantId);
            });
        } else if ("REVOKE".equals(action)) {
            afterCommit(() -> {
                entries.forEach(entry -> indexDispatcher.remove(tenantId, entry.getId(),
                    entry.getIndexedVersion(), entry.getVersion()));
                evidenceCache.invalidate(tenantId);
            });
        }
    }

    private void recordTransition(String tenantId, String resourceType, Long resourceId, String requestId,
                                  String requestHash, String action, String fromStatus, String toStatus,
                                  Integer version, Long reviewerId, Date expiresTime, String reason,
                                  Long operatorId) {
        NailKnowledgeGovernanceTransition transition = new NailKnowledgeGovernanceTransition();
        transition.setTenantId(tenantId);
        transition.setResourceType(resourceType);
        transition.setResourceId(resourceId);
        transition.setRequestId(requestId);
        transition.setRequestHash(requestHash);
        transition.setAction(action);
        transition.setFromStatus(fromStatus);
        transition.setToStatus(toStatus);
        transition.setResourceVersion(version);
        transition.setOperatorId(operatorId);
        transition.setReviewerId(reviewerId);
        transition.setExpiresTime(expiresTime);
        transition.setReason(reason);
        transitionMapper.insert(transition);
    }

    private NailKnowledgeGovernanceTransition findTransition(String tenantId, String requestId) {
        return transitionMapper.selectOne(Wrappers.<NailKnowledgeGovernanceTransition>lambdaQuery()
            .eq(NailKnowledgeGovernanceTransition::getTenantId, tenantId)
            .eq(NailKnowledgeGovernanceTransition::getRequestId, requestId).last("limit 1"), false);
    }

    private static void validateReplay(NailKnowledgeGovernanceTransition replay, String type, Long id,
                                       String action, String requestHash) {
        if (!type.equals(replay.getResourceType()) || !id.equals(replay.getResourceId())
            || !action.equals(replay.getAction()) || !requestHash.equals(replay.getRequestHash())) {
            throw new NailBusinessException(NailErrorCode.KNOWLEDGE_REQUEST_CONFLICT);
        }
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

    private NailKnowledgeDocument requireDocument(String tenantId, Long documentId) {
        NailKnowledgeDocument document = documentMapper.selectOne(Wrappers.<NailKnowledgeDocument>lambdaQuery()
            .eq(NailKnowledgeDocument::getTenantId, tenantId).eq(NailKnowledgeDocument::getId, documentId)
            .last("limit 1"), false);
        if (document == null) {
            throw new NailBusinessException(NailErrorCode.KNOWLEDGE_DOCUMENT_NOT_FOUND);
        }
        return document;
    }

    private List<NailKnowledgeEntry> documentEntries(String tenantId, Long documentId) {
        return entryMapper.selectList(Wrappers.<NailKnowledgeEntry>lambdaQuery()
            .eq(NailKnowledgeEntry::getTenantId, tenantId).eq(NailKnowledgeEntry::getDocumentId, documentId)
            .orderByAsc(NailKnowledgeEntry::getChunkIndex));
    }

    private static String transitionHash(String type, Long id, String action, String reason, Date expiresTime) {
        return ReceptionHashes.sha256(type, String.valueOf(id), action, reason,
            expiresTime == null ? "" : String.valueOf(expiresTime.getTime()));
    }

    private static void requireFutureExpiry(Date expiresTime) {
        if (expiresTime != null && !expiresTime.after(new Date())) {
            throw stateInvalid("知识过期时间必须晚于当前时间");
        }
    }

    private String requireReception() {
        return featureGuard.requireFeature(NailConstants.FEATURE_RECEPTION);
    }

    private static NailBusinessException stateInvalid(String message) {
        return new NailBusinessException(NailErrorCode.KNOWLEDGE_STATE_INVALID, message);
    }

    private static void afterCommit(Runnable action) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }

    private static KnowledgeEntryVo entryVo(NailKnowledgeEntry entry) {
        return KnowledgeEntryVo.builder().id(entry.getId()).title(entry.getTitle())
            .entryType(entry.getEntryType()).content(entry.getContent()).tagsJson(entry.getTagsJson())
            .documentId(entry.getDocumentId()).chunkIndex(entry.getChunkIndex()).chunkCount(entry.getChunkCount())
            .sourceName(entry.getSourceName()).vectorStatus(entry.getVectorStatus())
            .embeddingModel(entry.getEmbeddingModel()).embeddingDimension(entry.getEmbeddingDimension())
            .indexedVersion(entry.getIndexedVersion()).indexedTime(entry.getIndexedTime())
            .version(entry.getVersion()).status(entry.getStatus()).ownerId(entry.getOwnerId())
            .reviewerId(entry.getReviewerId()).submittedTime(entry.getSubmittedTime())
            .approvedTime(entry.getApprovedTime()).effectiveTime(entry.getEffectiveTime())
            .expiresTime(entry.getExpiresTime()).revokeReason(entry.getRevokeReason())
            .createTime(entry.getCreateTime()).updateTime(entry.getUpdateTime()).build();
    }

    private static KnowledgeDocumentVo documentVo(NailKnowledgeDocument document) {
        return KnowledgeDocumentVo.builder().id(document.getId()).fileName(document.getFileName())
            .mimeType(document.getMimeType()).fileSize(document.getFileSize()).entryType(document.getEntryType())
            .tagsJson(document.getTagsJson()).chunkCount(document.getChunkCount())
            .characterCount(document.getCharacterCount()).status(document.getStatus())
            .failureReason(document.getFailureReason()).version(document.getVersion())
            .ownerId(document.getOwnerId()).reviewerId(document.getReviewerId())
            .submittedTime(document.getSubmittedTime()).approvedTime(document.getApprovedTime())
            .effectiveTime(document.getEffectiveTime()).expiresTime(document.getExpiresTime())
            .revokeReason(document.getRevokeReason()).createTime(document.getCreateTime())
            .updateTime(document.getUpdateTime()).build();
    }
}
