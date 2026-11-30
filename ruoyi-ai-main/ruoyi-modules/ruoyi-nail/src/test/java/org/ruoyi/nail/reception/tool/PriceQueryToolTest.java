package org.ruoyi.nail.reception.tool;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.nail.catalog.domain.NailService;
import org.ruoyi.nail.catalog.domain.NailServiceVariant;
import org.ruoyi.nail.catalog.mapper.NailServiceMapper;
import org.ruoyi.nail.catalog.mapper.NailServiceVariantMapper;
import org.ruoyi.nail.shared.domain.NailRecordStatus;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class PriceQueryToolTest {
    @Mock private NailServiceMapper serviceMapper;
    @Mock private NailServiceVariantMapper variantMapper;

    @BeforeAll
    static void metadata() {
        init(NailService.class, "priceToolServiceTest");
        init(NailServiceVariant.class, "priceToolVariantTest");
    }

    @Test
    void enabledZeroStatusProducesPriceWithoutModelPath() {
        NailService service = new NailService();
        service.setId(1L);
        service.setName("光疗甲");
        NailServiceVariant variant = new NailServiceVariant();
        variant.setServiceId(1L);
        variant.setName("基础款");
        variant.setPriceCent(29800);
        variant.setDurationMinute(90);
        when(serviceMapper.selectList(any())).thenReturn(List.of(service));
        when(variantMapper.selectList(any())).thenReturn(List.of(variant));

        ReceptionToolResult result = new PriceQueryTool(serviceMapper, variantMapper)
            .execute(new ReceptionToolRequest("tenant-a", "光疗甲多少钱"));

        assertFalse(result.empty());
        assertTrue(result.content().contains("¥298"));
        assertEquals("0", NailRecordStatus.ENABLED);
    }

    private static void init(Class<?> type, String namespace) {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), namespace);
        assistant.setCurrentNamespace(namespace);
        TableInfoHelper.initTableInfo(assistant, type);
    }
}
