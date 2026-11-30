package org.ruoyi.nail.catalog.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.nail.catalog.domain.NailStyleAsset;
import org.ruoyi.nail.catalog.domain.NailStyleAssetAudit;
import org.ruoyi.nail.catalog.dto.NailStyleAssetUploadRequest;
import org.ruoyi.nail.catalog.dto.AdoptStyleAssetCommand;
import org.ruoyi.nail.catalog.dto.NailStyleAssetQuery;
import org.ruoyi.nail.catalog.dto.NailStyleAssetVo;
import org.ruoyi.nail.catalog.mapper.NailStyleAssetAuditMapper;
import org.ruoyi.nail.catalog.mapper.NailStyleAssetMapper;
import org.ruoyi.nail.catalog.media.StoredStyleMedia;
import org.ruoyi.nail.catalog.media.StyleAssetMediaStorage;
import org.ruoyi.nail.catalog.media.StyleImageValidator;
import org.ruoyi.nail.catalog.media.ValidatedStyleImage;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.mock.web.MockMultipartFile;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class StyleAssetServiceTest {

    private static final String REQUEST_ID = "style-upload-0001";

    @Mock
    private NailStyleAssetMapper assetMapper;
    @Mock
    private NailStyleAssetAuditMapper auditMapper;
    @Mock
    private TenantFeatureGuard featureGuard;
    @Mock
    private NailOperatorProvider operatorProvider;
    @Mock
    private StyleImageValidator imageValidator;
    @Mock
    private StyleAssetMediaStorage mediaStorage;

    private StyleAssetService service;

    @BeforeAll
    static void initializeMybatisMetadata() {
        initTableInfo(NailStyleAsset.class, "styleAssetServiceTest");
        initTableInfo(NailStyleAssetAudit.class, "styleAssetAuditTest");
    }

    @BeforeEach
    void setUp() {
        lenient().when(featureGuard.requireFeature("nail.catalog")).thenReturn("tenant-a");
        service = new StyleAssetService(assetMapper, auditMapper, featureGuard, operatorProvider,
            imageValidator, mediaStorage, new ObjectMapper());
    }

    @Test
    void unauthorizedCopyrightCannotBeMarkedAiUsable() {
        NailStyleAssetUploadRequest request = request("RESTRICTED", true);

        NailBusinessException error = assertThrows(NailBusinessException.class,
            () -> service.upload(REQUEST_ID, request));

        assertEquals(NailErrorCode.STYLE_ASSET_COPYRIGHT_FORBIDDEN, error.getErrorCode());
        verify(imageValidator, never()).validate(any(), any());
        verify(mediaStorage, never()).store(any(), any(), any());
    }

    @Test
    void uploadPersistsTenantScopedAssetAndAuditWithoutExposingObjectKey() {
        ValidatedStyleImage validated = image();
        when(imageValidator.validate(any(), any())).thenReturn(validated);
        when(mediaStorage.store(any(), any(), any())).thenAnswer(invocation -> {
            String tenant = invocation.getArgument(0);
            Long assetId = invocation.getArgument(1);
            return new StoredStyleMedia("tenant/" + tenant + "/style-assets/" + assetId + "/original.png",
                "tenant/" + tenant + "/style-assets/" + assetId + "/thumbnail.jpg");
        });
        when(mediaStorage.resolvePrivateUrl(any())).thenReturn("https://private.example/preview");
        when(operatorProvider.currentUserId()).thenReturn(7L);

        NailStyleAssetVo created = service.upload(REQUEST_ID, request("ORIGINAL", true));

        ArgumentCaptor<NailStyleAsset> asset = ArgumentCaptor.forClass(NailStyleAsset.class);
        verify(assetMapper).insert(asset.capture());
        assertEquals("tenant-a", asset.getValue().getTenantId());
        assertTrue(asset.getValue().getObjectKey().startsWith("tenant/tenant-a/style-assets/"));
        assertEquals("abc123", asset.getValue().getSha256());
        assertEquals(List.of("法式", "春季"), created.getTags());
        assertEquals("https://private.example/preview", created.getPreviewUrl());
        assertFalse(created.toString().contains("tenant/tenant-a"));

        ArgumentCaptor<NailStyleAssetAudit> audit = ArgumentCaptor.forClass(NailStyleAssetAudit.class);
        verify(auditMapper).insert(audit.capture());
        assertEquals("tenant-a", audit.getValue().getTenantId());
        assertEquals("CREATE", audit.getValue().getOperation());
        assertEquals(7L, audit.getValue().getOperatorId());
    }

    @Test
    void databaseConflictCleansUploadedObjectsWhenNoTransactionManagerIsActive() {
        when(imageValidator.validate(any(), any())).thenReturn(image());
        when(mediaStorage.store(any(), any(), any())).thenReturn(new StoredStyleMedia("original-key", "thumb-key"));
        when(assetMapper.insert(any(NailStyleAsset.class))).thenThrow(new DuplicateKeyException("duplicate"));

        NailBusinessException error = assertThrows(NailBusinessException.class,
            () -> service.upload(REQUEST_ID, request("ORIGINAL", false)));

        assertEquals(NailErrorCode.REQUEST_ID_CONFLICT, error.getErrorCode());
        verify(mediaStorage).delete("thumb-key");
        verify(mediaStorage).delete("original-key");
    }

    @Test
    void lookupRequiresTenantAndAssetId() {
        ArgumentCaptor<com.baomidou.mybatisplus.core.conditions.Wrapper<NailStyleAsset>> wrapper =
            ArgumentCaptor.forClass(com.baomidou.mybatisplus.core.conditions.Wrapper.class);
        when(assetMapper.selectOne(wrapper.capture(), org.mockito.ArgumentMatchers.eq(false))).thenReturn(null);

        assertThrows(NailBusinessException.class, () -> service.get(42L));

        com.baomidou.mybatisplus.core.conditions.AbstractWrapper<?, ?, ?> query =
            (com.baomidou.mybatisplus.core.conditions.AbstractWrapper<?, ?, ?>) wrapper.getValue();
        query.getSqlSegment();
        assertTrue(query.getParamNameValuePairs().containsValue("tenant-a"));
        assertTrue(query.getParamNameValuePairs().containsValue(42L));
    }

    @Test
    void adoptionPersistsCreationLineageAndRequestHash() {
        ValidatedStyleImage validated = image();
        when(mediaStorage.store(any(), any(), any())).thenAnswer(invocation -> {
            Long assetId = invocation.getArgument(1);
            return new StoredStyleMedia("tenant/tenant-a/style-assets/" + assetId + "/original.png",
                "tenant/tenant-a/style-assets/" + assetId + "/thumbnail.jpg");
        });
        when(mediaStorage.resolvePrivateUrl(any())).thenReturn("https://private.example/preview");
        when(operatorProvider.currentUserId()).thenReturn(7L);
        AdoptStyleAssetCommand command = new AdoptStyleAssetCommand("tenant-a", 90L, 100L,
            "creation-adopt-001", "request-hash", "春日法式", "法式", "清新", "粉色",
            "方圆", "手绘", List.of("春季"), "ORIGINAL", true, "ACTIVE");

        assertEquals("AI_CREATION", service.adoptCreationResult(command, validated).getSourceType());

        ArgumentCaptor<NailStyleAsset> asset = ArgumentCaptor.forClass(NailStyleAsset.class);
        verify(assetMapper).insert(asset.capture());
        assertEquals(90L, Long.valueOf(asset.getValue().getSourceCreationTaskId()));
        assertEquals(100L, asset.getValue().getSourceCreationResultId());
        ArgumentCaptor<NailStyleAssetAudit> audit = ArgumentCaptor.forClass(NailStyleAssetAudit.class);
        verify(auditMapper).insert(audit.capture());
        assertEquals("ADOPT", audit.getValue().getOperation());
        assertEquals("request-hash", audit.getValue().getRequestHash());
    }

    /** 缺省 pageSize 时回落 20 条，避免 PageQuery 默认的"查全部"；显式 pageSize 原样透传。 */
    @Test
    void listFallsBackToDefaultPageSizeWhenOmittedAndKeepsExplicitSize() {
        AtomicReference<Page<NailStyleAsset>> sent = new AtomicReference<>();
        when(assetMapper.selectPage(any(), any())).thenAnswer(invocation -> {
            Page<NailStyleAsset> page = invocation.getArgument(0);
            sent.set(page);
            return page;
        });

        service.list(new NailStyleAssetQuery(), new PageQuery(null, 1));
        assertEquals(20, sent.get().getSize());

        service.list(new NailStyleAssetQuery(), new PageQuery(60, 1));
        assertEquals(60, sent.get().getSize());
    }

    private static NailStyleAssetUploadRequest request(String copyright, boolean aiUsable) {
        NailStyleAssetUploadRequest request = new NailStyleAssetUploadRequest();
        request.setFile(new MockMultipartFile("file", "design.png", "image/png", new byte[]{1, 2, 3}));
        request.setName("春日法式");
        request.setTags(List.of("法式", "春季", "法式"));
        request.setCopyrightStatus(copyright);
        request.setAiUsable(aiUsable);
        return request;
    }

    private static ValidatedStyleImage image() {
        return new ValidatedStyleImage(new byte[]{1, 2, 3}, new byte[]{4, 5}, "image/png", ".png",
            1024, 768, "abc123");
    }

    private static void initTableInfo(Class<?> type, String namespace) {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), namespace);
        assistant.setCurrentNamespace(namespace);
        TableInfoHelper.initTableInfo(assistant, type);
    }
}
