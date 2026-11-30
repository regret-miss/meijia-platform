package org.ruoyi.nail.reception.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.nail.reception.domain.NailKnowledgeEntry;
import org.ruoyi.nail.reception.dto.KnowledgeEntryQuery;
import org.ruoyi.nail.reception.mapper.NailKnowledgeEntryMapper;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("dev")
class KnowledgeEntryServiceTest {

    /** 缺省 pageSize 时回落 20 条，避免 PageQuery 默认的"查全部"；显式 pageSize 原样透传。 */
    @Test
    void listFallsBackToDefaultPageSizeWhenOmittedAndKeepsExplicitSize() {
        NailKnowledgeEntryMapper entryMapper = mock(NailKnowledgeEntryMapper.class);
        TenantFeatureGuard featureGuard = mock(TenantFeatureGuard.class);
        when(featureGuard.requireFeature("nail.reception")).thenReturn("tenant-a");
        AtomicReference<Page<NailKnowledgeEntry>> sent = new AtomicReference<>();
        when(entryMapper.selectPage(any(), any())).thenAnswer(invocation -> {
            Page<NailKnowledgeEntry> page = invocation.getArgument(0);
            sent.set(page);
            return page;
        });
        KnowledgeEntryService service = new KnowledgeEntryService(entryMapper, featureGuard, null, null, null, null,
            null);

        service.list(new KnowledgeEntryQuery(), new PageQuery(null, 1));
        assertEquals(20, sent.get().getSize());

        service.list(new KnowledgeEntryQuery(), new PageQuery(100, 1));
        assertEquals(100, sent.get().getSize());
    }
}