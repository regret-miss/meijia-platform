package org.ruoyi.nail.reception.service;

import cn.hutool.core.util.IdUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import dev.langchain4j.data.document.parser.apache.tika.ApacheTikaDocumentParser;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.common.core.utils.StringUtils;
import org.ruoyi.common.json.utils.JsonUtils;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.document.KnowledgeDocumentChunker;
import org.ruoyi.nail.reception.document.KnowledgeDocumentCleaner;
import org.ruoyi.nail.reception.document.KnowledgeDocumentStorage;
import org.ruoyi.nail.reception.domain.NailKnowledgeDocument;
import org.ruoyi.nail.reception.domain.NailKnowledgeEntry;
import org.ruoyi.nail.reception.domain.NailKnowledgeGovernanceTransition;
import org.ruoyi.nail.reception.domain.KnowledgeStatus;
import org.ruoyi.nail.reception.dto.KnowledgeDocumentQuery;
import org.ruoyi.nail.reception.dto.KnowledgeDocumentUploadRequest;
import org.ruoyi.nail.reception.dto.KnowledgeDocumentVo;
import org.ruoyi.nail.reception.mapper.NailKnowledgeDocumentMapper;
import org.ruoyi.nail.reception.mapper.NailKnowledgeEntryMapper;
import org.ruoyi.nail.reception.rag.KnowledgeIndexDispatcher;
import org.ruoyi.nail.shared.NailConstants;
import org.ruoyi.nail.shared.NailPageQueries;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.request.NailRequestIds;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Date;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgeDocumentService {
    private static final String RESOURCE_TYPE = "DOCUMENT";
    private static final long MAX_FILE_BYTES = 10L * 1024 * 1024;
    private static final int MIN_TEXT_CHARACTERS = 20;
    private static final Set<String> EXTENSIONS = Set.of("pdf", "doc", "docx", "txt", "md", "markdown");
    private static final Set<String> PLAIN_TEXT_EXTENSIONS = Set.of("txt", "md", "markdown");

    /** 列表缺省页大小兜底：pageSize 缺省时回落 20 条（与前端分页默认一致），避免 PageQuery 默认的"查全部"。 */
    private static final int DEFAULT_PAGE_SIZE = 20;

    private final NailKnowledgeDocumentMapper documentMapper;
    private final NailKnowledgeEntryMapper entryMapper;
    private final KnowledgeDocumentCleaner cleaner;
    private final KnowledgeDocumentChunker chunker;
    private final KnowledgeDocumentStorage storage;
    private final KnowledgeIndexDispatcher indexDispatcher;
    private final ReceptionProperties properties;
    private final TenantFeatureGuard featureGuard;
    private final NailOperatorProvider operatorProvider;
    private final KnowledgeOperationJournal operationJournal;

    public TableDataInfo<KnowledgeDocumentVo> list(KnowledgeDocumentQuery query, PageQuery pageQuery) {
        String tenantId = requireReception();
        Page<NailKnowledgeDocument> page = documentMapper.selectPage(
            NailPageQueries.withDefaultSize(pageQuery, DEFAULT_PAGE_SIZE).build(),
            Wrappers.<NailKnowledgeDocument>lambdaQuery()
                .eq(NailKnowledgeDocument::getTenantId, tenantId)
                .like(StringUtils.isNotBlank(query.getFileName()), NailKnowledgeDocument::getFileName,
                    query.getFileName())
                .eq(StringUtils.isNotBlank(query.getEntryType()), NailKnowledgeDocument::getEntryType,
                    query.getEntryType())
                .eq(StringUtils.isNotBlank(query.getStatus()), NailKnowledgeDocument::getStatus,
                    query.getStatus())
                .orderByDesc(NailKnowledgeDocument::getUpdateTime));
        return TableDataInfo.build(page.convert(KnowledgeDocumentService::toVo));
    }

    @Transactional(rollbackFor = Exception.class)
    public KnowledgeDocumentVo upload(String requestId, KnowledgeDocumentUploadRequest request) {
        String tenantId = requireReception();
        String validRequestId = NailRequestIds.requireValid(requestId);
        MultipartFile file = request.getFile();
        byte[] bytes = readAndValidate(file);
        String fileName = safeFileName(file.getOriginalFilename());
        String sha256 = sha256(bytes);
        String tagsJson = normalizeTags(request.getTagsJson());
        String requestHash = ReceptionHashes.sha256("DOCUMENT", sha256, request.getEntryType(), tagsJson);

        NailKnowledgeGovernanceTransition operationReplay = operationJournal.find(tenantId, validRequestId);
        if (operationReplay != null) {
            operationJournal.requireReplay(operationReplay, RESOURCE_TYPE, operationReplay.getResourceId(),
                "CREATE", requestHash);
            return toVo(requireDocument(tenantId, operationReplay.getResourceId()));
        }
        NailKnowledgeDocument replay = findByRequest(tenantId, validRequestId);
        if (replay != null) {
            if (!requestHash.equals(replay.getRequestHash())) {
                throw new NailBusinessException(NailErrorCode.KNOWLEDGE_REQUEST_CONFLICT);
            }
            return toVo(replay);
        }
        NailKnowledgeDocument duplicate = documentMapper.selectOne(Wrappers.<NailKnowledgeDocument>lambdaQuery()
            .eq(NailKnowledgeDocument::getTenantId, tenantId).eq(NailKnowledgeDocument::getSha256, sha256)
            .eq(NailKnowledgeDocument::getDelFlag, "0").last("limit 1"), false);
        if (duplicate != null) {
            throw new NailBusinessException(NailErrorCode.KNOWLEDGE_DOCUMENT_DUPLICATE);
        }

        String cleaned = parseAndClean(bytes, fileName);
        List<String> chunks;
        try {
            chunks = chunker.split(cleaned);
        } catch (IllegalArgumentException invalid) {
            throw new NailBusinessException(NailErrorCode.KNOWLEDGE_DOCUMENT_INVALID,
                "文档过长或无法安全分块，请拆分后重新上传");
        }
        if (chunks.isEmpty()) {
            throw invalid("文档未提取到可用文本；扫描版 PDF 请先执行 OCR");
        }

        NailKnowledgeDocument document = new NailKnowledgeDocument();
        document.setId(IdUtil.getSnowflakeNextId());
        document.setTenantId(tenantId);
        document.setRequestId(validRequestId);
        document.setRequestHash(requestHash);
        document.setFileName(fileName);
        document.setMimeType(resolveMimeType(file));
        document.setFileSize((long) bytes.length);
        document.setSha256(sha256);
        document.setEntryType(request.getEntryType());
        document.setTagsJson(tagsJson);
        document.setChunkCount(chunks.size());
        document.setCharacterCount(cleaned.length());
        document.setStatus(KnowledgeStatus.DRAFT);
        document.setFailureReason("");
        document.setVersion(1);
        document.setOwnerId(operatorProvider.currentUserId());
        document.setRevokeReason("");
        document.setDelFlag("0");

        String objectKey;
        try {
            objectKey = storage.store(tenantId, document.getId(), fileName, bytes, document.getMimeType());
        } catch (RuntimeException failure) {
            throw new NailBusinessException(NailErrorCode.KNOWLEDGE_DOCUMENT_STORAGE_FAILED);
        }
        document.setObjectKey(objectKey);
        registerRollbackCleanup(objectKey);
        documentMapper.insert(document);

        for (int index = 0; index < chunks.size(); index++) {
            NailKnowledgeEntry entry = chunk(document, chunks.get(index), index, chunks.size());
            entryMapper.insert(entry);
        }
        operationJournal.record(tenantId, RESOURCE_TYPE, document.getId(), validRequestId, requestHash,
            "CREATE", "NONE", KnowledgeStatus.DRAFT, document.getVersion(), "上传知识文档草稿");
        return toVo(document);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long documentId, String requestId, String reason) {
        String tenantId = requireReception();
        String validRequestId = NailRequestIds.requireValid(requestId);
        String normalizedReason = normalizeDeleteReason(reason);
        String requestHash = ReceptionHashes.sha256("DELETE", RESOURCE_TYPE, String.valueOf(documentId),
            normalizedReason);
        NailKnowledgeGovernanceTransition replay = operationJournal.find(tenantId, validRequestId);
        if (replay != null) {
            operationJournal.requireReplay(replay, RESOURCE_TYPE, documentId, "DELETE", requestHash);
            return;
        }
        NailKnowledgeDocument document = requireDocument(tenantId, documentId);
        List<NailKnowledgeEntry> entries = entryMapper.selectList(Wrappers.<NailKnowledgeEntry>lambdaQuery()
            .eq(NailKnowledgeEntry::getTenantId, tenantId)
            .eq(NailKnowledgeEntry::getDocumentId, documentId));
        entryMapper.delete(Wrappers.<NailKnowledgeEntry>lambdaQuery()
            .eq(NailKnowledgeEntry::getTenantId, tenantId)
            .eq(NailKnowledgeEntry::getDocumentId, documentId));
        operationJournal.record(tenantId, RESOURCE_TYPE, documentId, validRequestId, requestHash,
            "DELETE", document.getStatus(), "DELETED", document.getVersion(), normalizedReason);
        documentMapper.delete(Wrappers.<NailKnowledgeDocument>lambdaQuery()
            .eq(NailKnowledgeDocument::getTenantId, tenantId)
            .eq(NailKnowledgeDocument::getId, documentId));
        afterCommit(() -> {
            entries.forEach(entry -> indexDispatcher.remove(tenantId, entry.getId(), entry.getIndexedVersion(),
                entry.getVersion()));
            try {
                storage.delete(document.getObjectKey());
            } catch (RuntimeException failure) {
                log.warn("Knowledge document cleanup failed, tenantId={}, documentId={}, type={}",
                    tenantId, documentId, failure.getClass().getSimpleName());
            }
        });
    }

    private NailKnowledgeEntry chunk(NailKnowledgeDocument document, String content, int index, int count) {
        NailKnowledgeEntry entry = new NailKnowledgeEntry();
        entry.setId(IdUtil.getSnowflakeNextId());
        entry.setTenantId(document.getTenantId());
        entry.setRequestId("doc-" + document.getId() + "-" + index);
        entry.setRequestHash(ReceptionHashes.sha256("DOCUMENT_CHUNK", document.getSha256(),
            Integer.toString(index), content));
        entry.setDocumentId(document.getId());
        entry.setChunkIndex(index + 1);
        entry.setChunkCount(count);
        entry.setSourceName(document.getFileName());
        entry.setTitle(stripExtension(document.getFileName()) + "（第 " + (index + 1) + "/" + count + " 段）");
        entry.setEntryType(document.getEntryType());
        entry.setContent(content);
        entry.setTagsJson(document.getTagsJson());
        entry.setVectorStatus("NOT_INDEXED");
        entry.setEmbeddingModel("");
        entry.setVersion(1);
        entry.setStatus(KnowledgeStatus.DRAFT);
        entry.setOwnerId(document.getOwnerId());
        entry.setRevokeReason("");
        entry.setDelFlag("0");
        return entry;
    }

    private byte[] readAndValidate(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw invalid("请选择非空文档");
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw invalid("文档不能超过 10 MB");
        }
        String fileName = safeFileName(file.getOriginalFilename());
        String extension = extension(fileName);
        if (!EXTENSIONS.contains(extension)) {
            throw invalid("仅支持 PDF、DOC、DOCX、TXT 和 Markdown 文档");
        }
        try {
            return file.getBytes();
        } catch (IOException failure) {
            throw invalid("文档读取失败，请重新上传");
        }
    }

    private String parseAndClean(byte[] bytes, String fileName) {
        if (PLAIN_TEXT_EXTENSIONS.contains(extension(fileName))
            && new String(bytes, StandardCharsets.UTF_8).isBlank()) {
            throw invalid("文档未提取到足够文本；扫描版 PDF 请先执行 OCR");
        }
        try {
            String text = new ApacheTikaDocumentParser().parse(new ByteArrayInputStream(bytes)).text();
            String cleaned = cleaner.clean(text);
            if (cleaned.length() < MIN_TEXT_CHARACTERS) {
                throw invalid("文档未提取到足够文本；扫描版 PDF 请先执行 OCR");
            }
            return cleaned;
        } catch (NailBusinessException expected) {
            throw expected;
        } catch (RuntimeException failure) {
            log.warn("Knowledge document parsing failed, fileName={}, type={}", fileName,
                failure.getClass().getSimpleName());
            throw invalid("文档解析失败，请确认文件未损坏且未加密");
        }
    }

    private static String normalizeTags(String value) {
        String json = StringUtils.isBlank(value) ? "[]" : value.trim();
        try {
            List<String> tags = JsonUtils.parseArray(json, String.class);
            if (tags.size() > 20 || tags.stream().anyMatch(tag -> tag == null || tag.isBlank() || tag.length() > 50)) {
                throw new IllegalArgumentException();
            }
            return JsonUtils.toJsonString(tags.stream().map(String::trim).distinct().toList());
        } catch (RuntimeException invalid) {
            throw new NailBusinessException(NailErrorCode.KNOWLEDGE_DOCUMENT_INVALID, "标签格式不正确");
        }
    }

    private static String normalizeDeleteReason(String reason) {
        String value = reason == null ? "" : reason.trim();
        if (value.isEmpty() || value.length() > 500) {
            throw invalid("删除原因不能为空且不能超过500字");
        }
        return value;
    }

    private NailKnowledgeDocument requireDocument(String tenantId, Long documentId) {
        NailKnowledgeDocument document = documentMapper.selectOne(Wrappers.<NailKnowledgeDocument>lambdaQuery()
            .eq(NailKnowledgeDocument::getTenantId, tenantId)
            .eq(NailKnowledgeDocument::getId, documentId).last("limit 1"), false);
        if (document == null) {
            throw new NailBusinessException(NailErrorCode.KNOWLEDGE_DOCUMENT_NOT_FOUND);
        }
        return document;
    }

    private NailKnowledgeDocument findByRequest(String tenantId, String requestId) {
        return documentMapper.selectOne(Wrappers.<NailKnowledgeDocument>lambdaQuery()
            .eq(NailKnowledgeDocument::getTenantId, tenantId)
            .eq(NailKnowledgeDocument::getRequestId, requestId).last("limit 1"), false);
    }

    private void dispatchAfterCommit(String tenantId, Long entryId) {
        if (properties.getRedis().isEnabled()) {
            afterCommit(() -> indexDispatcher.dispatch(tenantId, entryId));
        }
    }

    private void registerRollbackCleanup(String objectKey) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != TransactionSynchronization.STATUS_COMMITTED) {
                    try {
                        storage.delete(objectKey);
                    } catch (RuntimeException failure) {
                        log.warn("Rolled-back knowledge document cleanup failed, type={}",
                            failure.getClass().getSimpleName());
                    }
                }
            }
        });
    }

    private static void afterCommit(Runnable action) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }

    private String requireReception() {
        return featureGuard.requireFeature(NailConstants.FEATURE_RECEPTION);
    }

    private static KnowledgeDocumentVo toVo(NailKnowledgeDocument document) {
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

    private static NailBusinessException invalid(String message) {
        return new NailBusinessException(NailErrorCode.KNOWLEDGE_DOCUMENT_INVALID, message);
    }

    private static String safeFileName(String value) {
        String name = value == null ? "" : value.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).trim();
        if (name.isBlank() || name.length() > 255 || name.indexOf('\0') >= 0) {
            throw invalid("文档文件名不正确");
        }
        return name;
    }

    private static String extension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static String stripExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot <= 0 ? fileName : fileName.substring(0, dot);
    }

    private static String resolveMimeType(MultipartFile file) {
        String contentType = file.getContentType();
        return StringUtils.isBlank(contentType) ? "application/octet-stream" : contentType;
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
    }
}
