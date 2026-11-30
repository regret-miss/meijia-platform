package org.ruoyi.nail.creation.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.nail.catalog.dto.AdoptStyleAssetCommand;
import org.ruoyi.nail.catalog.dto.NailStyleAssetVo;
import org.ruoyi.nail.catalog.media.StyleImageValidator;
import org.ruoyi.nail.catalog.media.ValidatedStyleImage;
import org.ruoyi.nail.catalog.service.StyleAssetService;
import org.ruoyi.nail.creation.domain.CreationResult;
import org.ruoyi.nail.creation.dto.AdoptCreationResultRequest;
import org.ruoyi.nail.creation.lock.CreationResultLockExecutor;
import org.ruoyi.nail.creation.mapper.CreationResultMapper;
import org.ruoyi.nail.creation.media.CreationMediaStorage;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;

import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("dev")
@ExtendWith(MockitoExtension.class)
class CreationResultReviewServiceTest {
    private static final String ADOPT_REQUEST_ID = "creation-adopt-001";
    private static final String REJECT_REQUEST_ID = "creation-reject-01";

    @Mock private CreationResultMapper resultMapper;
    @Mock private CreationMediaStorage creationMediaStorage;
    @Mock private StyleImageValidator imageValidator;
    @Mock private StyleAssetService styleAssetService;
    @Mock private TenantFeatureGuard featureGuard;
    @Mock private NailOperatorProvider operatorProvider;
    @Mock private CreationResultLockExecutor lockExecutor;

    private CreationResultReviewService service;

    @BeforeAll
    static void metadata() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "resultReview");
        assistant.setCurrentNamespace("resultReview");
        TableInfoHelper.initTableInfo(assistant, CreationResult.class);
    }

    @BeforeEach
    void setUp() {
        when(featureGuard.requireFeature("nail.creation")).thenReturn("tenant-a");
        lenient().when(lockExecutor.execute(anyString(), any())).thenAnswer(invocation ->
            ((Supplier<?>) invocation.getArgument(1)).get());
        service = new CreationResultReviewService(resultMapper, creationMediaStorage, imageValidator,
            styleAssetService, featureGuard, operatorProvider, lockExecutor);
    }

    @Test
    void rejectWritesConditionalTenantScopedReview() {
        CreationResult pending = result("PENDING");
        when(resultMapper.selectOne(any(), eq(false))).thenReturn(null, pending);
        when(operatorProvider.currentUserId()).thenReturn(7L);
        when(resultMapper.rejectPending(eq("tenant-a"), eq(100L), eq("不符合门店风格"), eq(7L),
            eq(REJECT_REQUEST_ID), anyString(), any())).thenReturn(1);

        assertEquals("REJECTED", service.reject(100L, REJECT_REQUEST_ID, "不符合门店风格").getReviewStatus());

        verify(resultMapper).rejectPending(eq("tenant-a"), eq(100L), eq("不符合门店风格"),
            eq(7L), eq(REJECT_REQUEST_ID), anyString(), any());
    }

    @Test
    void adoptionRevalidatesImageAndCreatesOneFormalAsset() {
        CreationResult pending = result("PENDING");
        byte[] bytes = new byte[]{1, 2, 3};
        ValidatedStyleImage image = image("abc123");
        when(resultMapper.selectOne(any(), eq(false))).thenReturn(null, pending);
        when(creationMediaStorage.readResult("temporary-key", 10L * 1024 * 1024)).thenReturn(bytes);
        when(imageValidator.validate(bytes, "image/png")).thenReturn(image);
        NailStyleAssetVo asset = NailStyleAssetVo.builder().id(500L).build();
        when(styleAssetService.adoptCreationResult(any(), eq(image))).thenReturn(asset);
        when(operatorProvider.currentUserId()).thenReturn(7L);
        when(resultMapper.adoptPending(eq("tenant-a"), eq(100L), eq(500L), eq(""), eq(7L),
            eq(ADOPT_REQUEST_ID), anyString(), any())).thenReturn(1);

        assertEquals(500L, service.adopt(100L, ADOPT_REQUEST_ID, adoptRequest()).getId());

        ArgumentCaptor<AdoptStyleAssetCommand> command = ArgumentCaptor.forClass(AdoptStyleAssetCommand.class);
        verify(styleAssetService).adoptCreationResult(command.capture(), eq(image));
        assertEquals("tenant-a", command.getValue().tenantId());
        assertEquals(100L, command.getValue().sourceResultId());
        assertEquals(90L, command.getValue().sourceTaskId());
        verify(resultMapper).adoptPending(eq("tenant-a"), eq(100L), eq(500L), eq(""), eq(7L),
            eq(ADOPT_REQUEST_ID), anyString(), any());
    }

    @Test
    void repeatedAdoptionReturnsExistingAssetWithoutReadingObject() {
        AdoptCreationResultRequest request = adoptRequest();
        CreationResult adopted = result("ADOPTED");
        adopted.setReviewRequestId(ADOPT_REQUEST_ID);
        adopted.setReviewRequestHash(CreationResultRequestHasher.adopt(100L, request));
        adopted.setAdoptedStyleAssetId(500L);
        when(resultMapper.selectOne(any(), eq(false))).thenReturn(adopted);
        NailStyleAssetVo asset = NailStyleAssetVo.builder().id(500L).build();
        when(styleAssetService.getForTenant("tenant-a", 500L)).thenReturn(asset);

        assertEquals(500L, service.adopt(100L, ADOPT_REQUEST_ID, request).getId());

        verify(creationMediaStorage, never()).readResult(anyString(), anyLong());
        verify(styleAssetService, never()).adoptCreationResult(any(), any());
    }

    @Test
    void integrityMismatchCannotCreateFormalAsset() {
        CreationResult pending = result("PENDING");
        when(resultMapper.selectOne(any(), eq(false))).thenReturn(null, pending);
        when(creationMediaStorage.readResult(anyString(), anyLong())).thenReturn(new byte[]{1, 2, 3});
        when(imageValidator.validate(any(), eq("image/png"))).thenReturn(image("different"));

        NailBusinessException error = assertThrows(NailBusinessException.class,
            () -> service.adopt(100L, ADOPT_REQUEST_ID, adoptRequest()));

        assertEquals(NailErrorCode.CREATION_RESULT_INTEGRITY_FAILED, error.getErrorCode());
        verify(styleAssetService, never()).adoptCreationResult(any(), any());
    }

    @Test
    void forbiddenCopyrightFailsBeforeObjectRead() {
        AdoptCreationResultRequest request = adoptRequest();
        request.setCopyrightStatus("RESTRICTED");
        request.setAiUsable(true);

        NailBusinessException error = assertThrows(NailBusinessException.class,
            () -> service.adopt(100L, ADOPT_REQUEST_ID, request));

        assertEquals(NailErrorCode.STYLE_ASSET_COPYRIGHT_FORBIDDEN, error.getErrorCode());
        verify(resultMapper, never()).selectOne(any(), eq(false));
        verify(creationMediaStorage, never()).readResult(anyString(), anyLong());
    }

    private static CreationResult result(String status) {
        CreationResult result = new CreationResult();
        result.setId(100L);
        result.setTenantId("tenant-a");
        result.setTaskId(90L);
        result.setObjectKey("temporary-key");
        result.setSha256("abc123");
        result.setMimeType("image/png");
        result.setFileSize(3L);
        result.setWidth(100);
        result.setHeight(80);
        result.setReviewStatus(status);
        result.setReviewNote("");
        result.setSort(0);
        return result;
    }

    private static ValidatedStyleImage image(String sha256) {
        return new ValidatedStyleImage(new byte[]{1, 2, 3}, new byte[]{4, 5}, "image/png", ".png",
            100, 80, sha256);
    }

    private static AdoptCreationResultRequest adoptRequest() {
        AdoptCreationResultRequest request = new AdoptCreationResultRequest();
        request.setName("春日法式");
        request.setTags(List.of("法式", "春季"));
        request.setCopyrightStatus("ORIGINAL");
        request.setAiUsable(true);
        request.setStatus("ACTIVE");
        return request;
    }
}
