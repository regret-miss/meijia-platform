package org.ruoyi.nail.notification.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.notification.domain.NailOutboxEvent;
import org.ruoyi.nail.notification.domain.NailOutboxStatusCount;
import org.ruoyi.nail.notification.mapper.NailOutboxMapper;
import org.ruoyi.nail.shared.NailPageQueries;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Admin surface over the transaction outbox: the exception queue required by §4.12. Read paths
 * are tenant-scoped; the only write is {@link #retryDead}, a manual repair that re-enables a DEAD
 * event after a human fixed the root cause. Event creation stays exclusively with
 * {@link OutboxWriter}; this service never fabricates events.
 */
@Service
@RequiredArgsConstructor
public class OutboxQueryService {

    /** 异常事件列表改造前的默认条数：pageSize 缺省时回落，避免 PageQuery 默认的"查全部"。 */
    private static final int DEFAULT_PAGE_SIZE = 50;

    private final NailOutboxMapper mapper;

    /** 异常事件分页列表：status 为空时不限状态，返回标准分页对象（rows/total）。 */
    public TableDataInfo<NailOutboxEvent> listRecent(String tenantId, String status, PageQuery pageQuery) {
        String filter = status == null || status.isBlank() ? null : status;
        Page<NailOutboxEvent> page = mapper.selectPageRecent(
            NailPageQueries.withDefaultSize(pageQuery, DEFAULT_PAGE_SIZE).build(), tenantId, filter);
        return TableDataInfo.build(page);
    }

    public List<NailOutboxStatusCount> statusCounts(String tenantId) {
        return mapper.statusCounts(tenantId);
    }

    /** Manual repair with state pre-check: only DEAD events can be handed back to the dispatcher. */
    public void retryDead(String tenantId, Long eventId) {
        NailOutboxEvent event = mapper.findById(tenantId, eventId);
        if (event == null) {
            throw new NailBusinessException(NailErrorCode.NOTIFICATION_OUTBOX_NOT_FOUND);
        }
        if (!"DEAD".equals(event.getStatus())) {
            throw new NailBusinessException(NailErrorCode.NOTIFICATION_OUTBOX_STATE_INVALID);
        }
        mapper.resetToPending(tenantId, eventId);
    }
}