package org.ruoyi.nail.customer.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.utils.StringUtils;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.booking.service.BookingRequestHasher;
import org.ruoyi.nail.customer.domain.NailChannelUser;
import org.ruoyi.nail.customer.domain.ChannelContactStatus;
import org.ruoyi.nail.customer.domain.CustomerChannelBindingStatus;
import org.ruoyi.nail.customer.domain.NailCustomerChannelBinding;
import org.ruoyi.nail.customer.domain.NailCustomerProfile;
import org.ruoyi.nail.customer.dto.CreateManualCustomerRequest;
import org.ruoyi.nail.customer.dto.CustomerQuery;
import org.ruoyi.nail.customer.dto.CustomerVo;
import org.ruoyi.nail.customer.mapper.NailChannelUserMapper;
import org.ruoyi.nail.customer.mapper.NailCustomerChannelBindingMapper;
import org.ruoyi.nail.customer.mapper.NailCustomerProfileMapper;
import org.ruoyi.nail.shared.NailConstants;
import org.ruoyi.nail.shared.NailPageQueries;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.request.NailRequestIds;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CustomerProfileService {

    /** 列表缺省页大小兜底：pageSize 缺省时回落 20 条（与前端分页默认一致），避免 PageQuery 默认的"查全部"。 */
    private static final int DEFAULT_PAGE_SIZE = 20;

    private final NailChannelUserMapper channelUserMapper;
    private final NailCustomerChannelBindingMapper bindingMapper;
    private final NailCustomerProfileMapper customerMapper;
    private final TenantFeatureGuard featureGuard;
    private final NailOperatorProvider operatorProvider;

    public TableDataInfo<CustomerVo> list(CustomerQuery query, PageQuery pageQuery) {
        String tenantId = requireBooking();
        Page<NailCustomerProfile> page = customerMapper.selectPage(
            NailPageQueries.withDefaultSize(pageQuery, DEFAULT_PAGE_SIZE).build(),
            Wrappers.<NailCustomerProfile>lambdaQuery()
                .eq(NailCustomerProfile::getTenantId, tenantId)
                .like(StringUtils.isNotBlank(query.getName()), NailCustomerProfile::getName, query.getName())
                .eq(StringUtils.isNotBlank(query.getStatus()), NailCustomerProfile::getStatus, query.getStatus())
                .orderByDesc(NailCustomerProfile::getLastVisitTime)
                .orderByDesc(NailCustomerProfile::getCreateTime));
        return TableDataInfo.build(page.convert(this::toVo));
    }

    public CustomerVo get(Long customerId) {
        return toVo(requireCustomer(requireBooking(), customerId));
    }

    @Transactional(rollbackFor = Exception.class)
    public CustomerVo createManual(String requestId, CreateManualCustomerRequest request) {
        String tenantId = requireBooking();
        String validRequestId = NailRequestIds.requireValid(requestId);
        String requestHash = BookingRequestHasher.manualCustomer(request);
        NailChannelUser existing = findChannelByRequest(tenantId, validRequestId);
        if (existing != null) {
            return existingCustomer(tenantId, existing, requestHash);
        }
        NailChannelUser channelUser = new NailChannelUser();
        channelUser.setTenantId(tenantId);
        channelUser.setRequestId(validRequestId);
        channelUser.setRequestHash(requestHash);
        channelUser.setChannelCode("MANUAL");
        channelUser.setExternalUserId("manual:" + validRequestId);
        channelUser.setUnionId("");
        channelUser.setNickname(request.getName().trim());
        channelUser.setAvatarUrl("");
        channelUser.setPhoneMasked(clean(request.getPhoneMasked()));
        channelUser.setStatus(ChannelContactStatus.CUSTOMER);
        channelUser.setDelFlag("0");
        try {
            channelUserMapper.insert(channelUser);
        } catch (DuplicateKeyException conflict) {
            NailChannelUser raced = findChannelByRequest(tenantId, validRequestId);
            if (raced != null) {
                return existingCustomer(tenantId, raced, requestHash);
            }
            throw new NailBusinessException(NailErrorCode.BOOKING_REQUEST_CONFLICT);
        }

        NailCustomerProfile customer = new NailCustomerProfile();
        customer.setTenantId(tenantId);
        customer.setChannelUserId(channelUser.getId());
        customer.setName(request.getName().trim());
        customer.setPhoneMasked(clean(request.getPhoneMasked()));
        customer.setTagsJson("[]");
        customer.setPreferenceJson("{}");
        customer.setVisitCount(0);
        customer.setConsumeTotalCent(0L);
        customer.setDormantFlag(false);
        customer.setStatus("ACTIVE");
        customer.setDelFlag("0");
        customerMapper.insert(customer);
        NailCustomerChannelBinding binding = new NailCustomerChannelBinding();
        binding.setTenantId(tenantId);
        binding.setChannelUserId(channelUser.getId());
        binding.setCustomerId(customer.getId());
        binding.setStatus(CustomerChannelBindingStatus.ACTIVE);
        binding.setVersion(0);
        binding.setBoundReason("人工客户建档");
        binding.setBoundBy(operatorProvider.currentUserId());
        binding.setBoundTime(new java.util.Date());
        binding.setUnboundReason("");
        binding.setDelFlag("0");
        bindingMapper.insert(binding);
        return toVo(customer);
    }

    private CustomerVo existingCustomer(String tenantId, NailChannelUser channelUser, String requestHash) {
        if (!requestHash.equals(channelUser.getRequestHash())) {
            throw new NailBusinessException(NailErrorCode.BOOKING_REQUEST_CONFLICT);
        }
        NailCustomerProfile customer = customerMapper.selectOne(Wrappers.<NailCustomerProfile>lambdaQuery()
            .eq(NailCustomerProfile::getTenantId, tenantId)
            .eq(NailCustomerProfile::getChannelUserId, channelUser.getId())
            .last("limit 1"), false);
        if (customer == null) {
            throw new IllegalStateException("Manual channel user is missing its customer profile");
        }
        return toVo(customer);
    }

    private NailChannelUser findChannelByRequest(String tenantId, String requestId) {
        return channelUserMapper.selectOne(Wrappers.<NailChannelUser>lambdaQuery()
            .eq(NailChannelUser::getTenantId, tenantId)
            .eq(NailChannelUser::getRequestId, requestId)
            .last("limit 1"), false);
    }

    private NailCustomerProfile requireCustomer(String tenantId, Long customerId) {
        NailCustomerProfile customer = customerMapper.selectOne(Wrappers.<NailCustomerProfile>lambdaQuery()
            .eq(NailCustomerProfile::getTenantId, tenantId)
            .eq(NailCustomerProfile::getId, customerId)
            .last("limit 1"), false);
        if (customer == null) {
            throw new NailBusinessException(NailErrorCode.CUSTOMER_NOT_FOUND);
        }
        return customer;
    }

    private CustomerVo toVo(NailCustomerProfile customer) {
        return CustomerVo.builder()
            .id(customer.getId()).name(customer.getName()).phoneMasked(customer.getPhoneMasked())
            .visitCount(customer.getVisitCount()).consumeTotalCent(customer.getConsumeTotalCent())
            .lastVisitTime(customer.getLastVisitTime()).nextRefillDate(customer.getNextRefillDate())
            .dormantFlag(customer.getDormantFlag()).status(customer.getStatus())
            .createTime(customer.getCreateTime()).updateTime(customer.getUpdateTime()).build();
    }

    private String requireBooking() {
        return featureGuard.requireFeature(NailConstants.FEATURE_BOOKING);
    }

    private static String clean(String value) {
        return StringUtils.defaultString(value).trim();
    }
}
