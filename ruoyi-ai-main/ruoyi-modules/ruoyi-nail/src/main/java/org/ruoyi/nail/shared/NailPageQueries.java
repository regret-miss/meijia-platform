package org.ruoyi.nail.shared;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.ruoyi.common.mybatis.core.page.PageQuery;

/**
 * 分页参数兜底：{@link PageQuery} 自带的默认页大小是 {@code Integer.MAX_VALUE}（语义是"查全部"），
 * 分页化改造后的端点一旦被调用方省略 pageSize，就会从改造前的"截断"变成"全表扫描"。
 * 因此每个端点在 pageSize 缺省时回落到改造前的默认条数，显式传入的 pageSize 原样尊重（不夹取）。
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class NailPageQueries {

    /** pageSize 缺省或非正数时用 {@code defaultSize} 兜底，否则返回原查询对象（不夹取显式值）。 */
    public static PageQuery withDefaultSize(PageQuery query, int defaultSize) {
        Integer pageSize = query.getPageSize();
        // 非正数必须兜底：MyBatis-Plus 在 size<0 时直接跳过分页，等于"查全部"，
        // 手工构造 ?pageSize=-1 就能绕过这个兜底
        if (pageSize != null && pageSize > 0) {
            return query;
        }
        PageQuery fallback = new PageQuery(defaultSize, query.getPageNum());
        fallback.setOrderByColumn(query.getOrderByColumn());
        fallback.setIsAsc(query.getIsAsc());
        return fallback;
    }
}