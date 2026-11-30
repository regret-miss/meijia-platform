package org.ruoyi.nail.reception.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.nail.reception.document.KnowledgeDocumentCleaner;
import org.ruoyi.nail.reception.domain.NailKnowledgeDocument;
import org.ruoyi.nail.reception.dto.KnowledgeDocumentQuery;
import org.ruoyi.nail.reception.mapper.NailKnowledgeDocumentMapper;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("dev")
class KnowledgeDocumentServiceTest {

    private final KnowledgeDocumentService service = new KnowledgeDocumentService(
        null, null, new KnowledgeDocumentCleaner(), null, null, null, null, null, null, null);

    @Test
    void rejectsBlankPlainTextDocumentsWithActionableMessage() {
        byte[] blankContent = " \r\n\t".getBytes(StandardCharsets.UTF_8);

        for (String fileName : List.of("blank.txt", "blank.md", "blank.markdown")) {
            NailBusinessException error = assertThrows(NailBusinessException.class,
                () -> ReflectionTestUtils.invokeMethod(service, "parseAndClean", blankContent, fileName));

            assertEquals(NailErrorCode.KNOWLEDGE_DOCUMENT_INVALID, error.getErrorCode());
            assertEquals("文档未提取到足够文本；扫描版 PDF 请先执行 OCR", error.getMessage());
        }
    }

    /** 缺省 pageSize 时回落 20 条，避免 PageQuery 默认的"查全部"；显式 pageSize 原样透传。 */
    @Test
    void listFallsBackToDefaultPageSizeWhenOmittedAndKeepsExplicitSize() {
        NailKnowledgeDocumentMapper documentMapper = mock(NailKnowledgeDocumentMapper.class);
        TenantFeatureGuard featureGuard = mock(TenantFeatureGuard.class);
        when(featureGuard.requireFeature("nail.reception")).thenReturn("tenant-a");
        AtomicReference<Page<NailKnowledgeDocument>> sent = new AtomicReference<>();
        when(documentMapper.selectPage(any(), any())).thenAnswer(invocation -> {
            Page<NailKnowledgeDocument> page = invocation.getArgument(0);
            sent.set(page);
            return page;
        });
        KnowledgeDocumentService listService = new KnowledgeDocumentService(documentMapper, null, null, null, null,
            null, null, featureGuard, null, null);

        listService.list(new KnowledgeDocumentQuery(), new PageQuery(null, 1));
        assertEquals(20, sent.get().getSize());

        listService.list(new KnowledgeDocumentQuery(), new PageQuery(100, 1));
        assertEquals(100, sent.get().getSize());
    }
}
