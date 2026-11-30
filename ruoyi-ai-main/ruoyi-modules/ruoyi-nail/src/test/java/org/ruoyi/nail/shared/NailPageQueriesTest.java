package org.ruoyi.nail.shared;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.common.mybatis.core.page.PageQuery;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * 分页缺省兜底的行为：只有"缺省或非正数"才回落默认条数，
 * 显式传入的正数一律原样透传（不夹取）。
 *
 * <p>非正数必须兜底的原因：MyBatis-Plus 在 size &lt; 0 时跳过分页，等价于"查全部"，
 * 手工构造 {@code ?pageSize=-1} 就能绕过兜底。</p>
 */
@Tag("dev")
class NailPageQueriesTest {

    @Test
    void missingOrNonPositivePageSizeFallsBackToTheEndpointDefault() {
        assertEquals(50, NailPageQueries.withDefaultSize(new PageQuery(null, 1), 50).getPageSize());
        assertEquals(50, NailPageQueries.withDefaultSize(new PageQuery(0, 1), 50).getPageSize());
        assertEquals(50, NailPageQueries.withDefaultSize(new PageQuery(-1, 1), 50).getPageSize());
    }

    @Test
    void explicitPositivePageSizeIsPassedThroughUntouched() {
        PageQuery query = new PageQuery(200, 3);

        assertSame(query, NailPageQueries.withDefaultSize(query, 20));
    }

    @Test
    void fallbackKeepsThePageNumberAndOrdering() {
        PageQuery query = new PageQuery(0, 7);
        query.setOrderByColumn("create_time");
        query.setIsAsc("desc");

        PageQuery fallback = NailPageQueries.withDefaultSize(query, 20);

        assertEquals(7, fallback.getPageNum());
        assertEquals(20, fallback.getPageSize());
        assertEquals("create_time", fallback.getOrderByColumn());
        assertEquals("desc", fallback.getIsAsc());
    }
}