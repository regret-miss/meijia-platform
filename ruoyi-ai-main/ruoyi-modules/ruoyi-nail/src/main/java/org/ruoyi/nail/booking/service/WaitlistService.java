package org.ruoyi.nail.booking.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.booking.domain.NailScheduleSlot;
import org.ruoyi.nail.booking.domain.NailWaitlist;
import org.ruoyi.nail.booking.dto.CreateWaitlistRequest;
import org.ruoyi.nail.booking.dto.WaitlistVo;
import org.ruoyi.nail.booking.mapper.NailWaitlistMapper;
import org.ruoyi.nail.catalog.domain.NailServiceVariant;
import org.ruoyi.nail.catalog.mapper.NailServiceVariantMapper;
import org.ruoyi.nail.customer.domain.NailCustomerProfile;
import org.ruoyi.nail.customer.mapper.NailCustomerProfileMapper;
import org.ruoyi.nail.shared.NailConstants;
import org.ruoyi.nail.shared.NailPageQueries;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.request.NailRequestIds;
import org.ruoyi.nail.shared.security.NailOperatorContext;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;
import org.ruoyi.nail.touch.service.TouchTaskPlanner;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.Date;
import java.util.List;

@Service
@RequiredArgsConstructor
public class WaitlistService {

    /** 列表缺省页大小兜底：pageSize 缺省时回落 20 条（与前端分页默认一致），避免 PageQuery 默认的"查全部"。 */
    private static final int DEFAULT_PAGE_SIZE = 20;

    private final NailWaitlistMapper waitlistMapper;
    private final NailCustomerProfileMapper customerMapper;
    private final NailServiceVariantMapper variantMapper;
    private final TenantFeatureGuard featureGuard;
    private final TouchTaskPlanner touchTaskPlanner;
    private final NailOperatorProvider operatorProvider;

    @Transactional(rollbackFor = Exception.class)
    public WaitlistVo create(String requestId, CreateWaitlistRequest request) {
        String tenantId = requireBooking();
        String validRequestId = NailRequestIds.requireValid(requestId);
        ScheduleSlotService.validateRange(request.getPreferredStartTime(), request.getPreferredEndTime(),
            Duration.ofDays(30), "候补");
        Date expiry = request.getExpireTime() == null ? request.getPreferredEndTime() : request.getExpireTime();
        if (expiry.before(request.getPreferredStartTime())) {
            throw new NailBusinessException(NailErrorCode.BOOKING_INPUT_INVALID, "候补过期时间不能早于期望开始时间");
        }
        String requestHash = BookingRequestHasher.waitlist(request, expiry);
        NailWaitlist existing = findByRequest(tenantId, validRequestId);
        if (existing != null) {
            return idempotent(existing, requestHash);
        }
        requireCustomer(tenantId, request.getCustomerId());
        requireVariant(tenantId, request.getServiceVariantId());
        NailWaitlist waitlist = new NailWaitlist();
        waitlist.setTenantId(tenantId);
        waitlist.setRequestId(validRequestId);
        waitlist.setRequestHash(requestHash);
        waitlist.setCustomerId(request.getCustomerId());
        waitlist.setServiceVariantId(request.getServiceVariantId());
        waitlist.setPreferredStartTime(request.getPreferredStartTime());
        waitlist.setPreferredEndTime(request.getPreferredEndTime());
        waitlist.setStatus("WAITING");
        waitlist.setExpireTime(expiry);
        waitlist.setDelFlag("0");
        // 候补同样可能由接待工具池线程创建（满员分支）：有操作人时显式落库，避免 create_by 退化成 -1
        NailOperatorContext.stampOperator(waitlist, operatorProvider.currentUserId());
        try {
            waitlistMapper.insert(waitlist);
        } catch (DuplicateKeyException conflict) {
            NailWaitlist raced = findByRequest(tenantId, validRequestId);
            if (raced != null) {
                return idempotent(raced, requestHash);
            }
            throw new NailBusinessException(NailErrorCode.BOOKING_REQUEST_CONFLICT);
        }
        return toVo(waitlist);
    }

    public TableDataInfo<WaitlistVo> list(PageQuery pageQuery) {
        String tenantId = requireBooking();
        Page<NailWaitlist> page = waitlistMapper.selectPage(
            NailPageQueries.withDefaultSize(pageQuery, DEFAULT_PAGE_SIZE).build(),
            Wrappers.<NailWaitlist>lambdaQuery()
                .eq(NailWaitlist::getTenantId, tenantId)
                .orderByAsc(NailWaitlist::getStatus)
                .orderByAsc(NailWaitlist::getPreferredStartTime));
        return TableDataInfo.build(page.convert(this::toVo));
    }

    /**
     * 释放名额后，通知候补队列中下一位匹配的客户（若有）。
     * 由 {@link AppointmentService} 在取消/爽约释放名额时调用。
     * 只通知 1 位，避免一窝蜂超卖。
     */
    @Transactional(rollbackFor = Exception.class)
    public void notifyNext(String tenantId, NailScheduleSlot slot, Long serviceVariantId) {
        Date now = new Date();
        List<NailWaitlist> waiting = waitlistMapper.selectWaitingByService(tenantId, serviceVariantId,
            slot.getStartTime(), now, 1);
        if (waiting.isEmpty()) {
            return;
        }
        NailWaitlist next = waiting.get(0);
        // 原子标记 NOTIFIED，防止并发重复通知
        if (waitlistMapper.markNotified(tenantId, next.getId(), now) != 1) {
            return;
        }
        // 立即通知（notifyTime = now，交由触达任务发送）
        touchTaskPlanner.scheduleWaitlistNotify(tenantId, next.getId(), next.getCustomerId(), now, now);
    }

    private void requireCustomer(String tenantId, Long customerId) {
        Long count = customerMapper.selectCount(Wrappers.<NailCustomerProfile>lambdaQuery()
            .eq(NailCustomerProfile::getTenantId, tenantId)
            .eq(NailCustomerProfile::getId, customerId)
            .eq(NailCustomerProfile::getStatus, "ACTIVE"));
        if (count == null || count != 1) {
            throw new NailBusinessException(NailErrorCode.CUSTOMER_NOT_FOUND);
        }
    }

    private void requireVariant(String tenantId, Long variantId) {
        Long count = variantMapper.selectCount(Wrappers.<NailServiceVariant>lambdaQuery()
            .eq(NailServiceVariant::getTenantId, tenantId)
            .eq(NailServiceVariant::getId, variantId)
            .eq(NailServiceVariant::getStatus, "0"));
        if (count == null || count != 1) {
            throw new NailBusinessException(NailErrorCode.BOOKING_INPUT_INVALID, "服务价目不存在或已停用");
        }
    }

    private NailWaitlist findByRequest(String tenantId, String requestId) {
        return waitlistMapper.selectOne(Wrappers.<NailWaitlist>lambdaQuery()
            .eq(NailWaitlist::getTenantId, tenantId)
            .eq(NailWaitlist::getRequestId, requestId)
            .last("limit 1"), false);
    }

    private WaitlistVo idempotent(NailWaitlist existing, String requestHash) {
        if (!requestHash.equals(existing.getRequestHash())) {
            throw new NailBusinessException(NailErrorCode.BOOKING_REQUEST_CONFLICT);
        }
        return toVo(existing);
    }

    private WaitlistVo toVo(NailWaitlist waitlist) {
        return WaitlistVo.builder()
            .id(waitlist.getId()).customerId(waitlist.getCustomerId())
            .serviceVariantId(waitlist.getServiceVariantId())
            .preferredStartTime(waitlist.getPreferredStartTime()).preferredEndTime(waitlist.getPreferredEndTime())
            .status(waitlist.getStatus()).expireTime(waitlist.getExpireTime()).createTime(waitlist.getCreateTime()).build();
    }

    private String requireBooking() {
        return featureGuard.requireFeature(NailConstants.FEATURE_BOOKING);
    }
}
