package org.ruoyi.nail.reception.service;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.nail.booking.mapper.NailScheduleSlotMapper;
import org.ruoyi.nail.catalog.domain.NailServiceVariant;
import org.ruoyi.nail.catalog.mapper.NailServiceVariantMapper;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class AppointmentSlotResolverTest {

    @Mock private NailServiceVariantMapper variantMapper;
    @Mock private NailScheduleSlotMapper slotMapper;

    private AppointmentSlotResolver resolver;

    @Test
    void parseTimeWindowSupportsCommonChinesePhrases() {
        resolver = new AppointmentSlotResolver(variantMapper, slotMapper);
        assertNotNull(resolver.parseTimeWindow("明天下午"));
        assertNotNull(resolver.parseTimeWindow("后天上午"));
        assertNotNull(resolver.parseTimeWindow("周末"));
        assertNotNull(resolver.parseTimeWindow("今天"));
        assertNotNull(resolver.parseTimeWindow("下周"));
    }

    @Test
    void parseTimeWindowRejectsVaguePhrases() {
        resolver = new AppointmentSlotResolver(variantMapper, slotMapper);
        assertNull(resolver.parseTimeWindow("过年的时候"));
        assertNull(resolver.parseTimeWindow("有空的时候"));
        assertNull(resolver.parseTimeWindow(""));
        assertNull(resolver.parseTimeWindow(null));
    }

    @Test
    void serviceResolvesOnlyWhenUnique() {
        resolver = new AppointmentSlotResolver(variantMapper, slotMapper);
        NailServiceVariant single = new NailServiceVariant();
        single.setId(10L);
        when(variantMapper.selectActiveByName(eq("t"), eq("纯色"))).thenReturn(List.of(single));
        assertEquals(10L, resolver.resolveService("t", "纯色"));

        NailServiceVariant a = new NailServiceVariant();
        a.setId(1L);
        NailServiceVariant b = new NailServiceVariant();
        b.setId(2L);
        when(variantMapper.selectActiveByName(eq("t"), eq("光疗")))
            .thenReturn(List.of(a, b));
        assertNull(resolver.resolveService("t", "光疗"), "多个匹配是歧义，必须拒绝");
    }

    @Test
    void timeWindowParsesToReasonableRange() {
        resolver = new AppointmentSlotResolver(variantMapper, slotMapper);
        AppointmentSlotResolver.TimeWindow w = resolver.parseTimeWindow("明天下午");
        assertTrue(w.from().before(w.to()), "开始必须早于结束");
    }
}