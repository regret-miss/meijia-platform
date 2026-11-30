package org.ruoyi.nail.customer.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.utils.StringUtils;
import org.ruoyi.nail.customer.domain.CustomerPreferenceSource;
import org.ruoyi.nail.customer.domain.CustomerPreferenceStatus;
import org.ruoyi.nail.customer.domain.NailCustomerPreference;
import org.ruoyi.nail.customer.domain.NailCustomerProfile;
import org.ruoyi.nail.customer.dto.CreateCustomerPreferenceRequest;
import org.ruoyi.nail.customer.dto.CustomerPreferenceVo;
import org.ruoyi.nail.customer.dto.RevokeCustomerPreferenceRequest;
import org.ruoyi.nail.customer.mapper.NailCustomerPreferenceMapper;
import org.ruoyi.nail.customer.mapper.NailCustomerProfileMapper;
import org.ruoyi.nail.shared.NailConstants;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.request.NailRequestIds;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class CustomerPreferenceService {
    private final NailCustomerPreferenceMapper preferenceMapper;
    private final NailCustomerProfileMapper customerMapper;
    private final TenantFeatureGuard featureGuard;
    private final NailOperatorProvider operatorProvider;

    public List<CustomerPreferenceVo> list(Long customerId) {
        String tenantId = requireBooking();
        requireCustomer(tenantId, customerId);
        return preferenceMapper.selectList(Wrappers.<NailCustomerPreference>lambdaQuery()
                .eq(NailCustomerPreference::getTenantId, tenantId)
                .eq(NailCustomerPreference::getCustomerId, customerId)
                .orderByDesc(NailCustomerPreference::getConfirmedTime)
                .orderByDesc(NailCustomerPreference::getId))
            .stream().map(CustomerPreferenceService::toVo).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public CustomerPreferenceVo create(Long customerId, String requestId,
                                       CreateCustomerPreferenceRequest request) {
        String tenantId = requireBooking();
        String validRequestId = NailRequestIds.requireValid(requestId);
        String requestHash = PreferenceRequestHasher.create(customerId, request);
        NailCustomerPreference repeated = findByCreateRequest(tenantId, validRequestId);
        if (repeated != null) {
            return repeatedCreate(repeated, customerId, requestHash);
        }
        requireCustomer(tenantId, customerId);
        String sourceType = clean(request.sourceType()).toUpperCase(Locale.ROOT);
        String sourceChannel = clean(request.sourceChannel()).toUpperCase(Locale.ROOT);
        String sourceReference = clean(request.sourceReference());
        if (!CustomerPreferenceSource.isValid(sourceType)) {
            throw new NailBusinessException(NailErrorCode.CUSTOMER_PREFERENCE_INVALID,
                "偏好来源必须是客户明确确认或店员录入");
        }
        if (CustomerPreferenceSource.CUSTOMER_EXPLICIT.equals(sourceType)
            && (sourceChannel.isEmpty() || sourceReference.isEmpty())) {
            throw new NailBusinessException(NailErrorCode.CUSTOMER_PREFERENCE_INVALID,
                "客户明确确认的偏好必须记录来源渠道和消息依据");
        }

        Long operatorId = operatorProvider.currentUserId();
        Date now = new Date();
        NailCustomerPreference preference = new NailCustomerPreference();
        preference.setTenantId(tenantId);
        preference.setCustomerId(customerId);
        preference.setPreferenceKey(clean(request.preferenceKey()).toUpperCase(Locale.ROOT));
        preference.setPreferenceValue(clean(request.preferenceValue()));
        preference.setSourceType(sourceType);
        preference.setSourceChannel(sourceChannel);
        preference.setSourceReference(sourceReference);
        preference.setStatus(CustomerPreferenceStatus.CONFIRMED);
        preference.setConfirmedBy(operatorId);
        preference.setConfirmedTime(now);
        preference.setRevokeReason("");
        preference.setCreateRequestId(validRequestId);
        preference.setCreateRequestHash(requestHash);
        preference.setVersion(0);
        preference.setDelFlag("0");
        try {
            preferenceMapper.insert(preference);
        } catch (DuplicateKeyException conflict) {
            NailCustomerPreference raced = findByCreateRequest(tenantId, validRequestId);
            if (raced != null) {
                return repeatedCreate(raced, customerId, requestHash);
            }
            throw conflict;
        }
        return toVo(preference);
    }

    @Transactional(rollbackFor = Exception.class)
    public CustomerPreferenceVo revoke(Long customerId, Long preferenceId, String requestId,
                                       RevokeCustomerPreferenceRequest request) {
        String tenantId = requireBooking();
        String validRequestId = NailRequestIds.requireValid(requestId);
        String reason = clean(request.reason());
        String requestHash = PreferenceRequestHasher.revoke(customerId, preferenceId, reason);
        NailCustomerPreference repeated = findByRevokeRequest(tenantId, validRequestId);
        if (repeated != null) {
            return repeatedRevoke(repeated, customerId, preferenceId, requestHash);
        }
        requireCustomer(tenantId, customerId);
        NailCustomerPreference preference = preferenceMapper.selectForUpdate(tenantId, customerId, preferenceId);
        if (preference == null) {
            throw new NailBusinessException(NailErrorCode.CUSTOMER_PREFERENCE_NOT_FOUND);
        }
        if (!CustomerPreferenceStatus.CONFIRMED.equals(preference.getStatus())) {
            throw new NailBusinessException(NailErrorCode.CUSTOMER_PREFERENCE_STATE_INVALID);
        }
        preference.setStatus(CustomerPreferenceStatus.REVOKED);
        preference.setRevokedBy(operatorProvider.currentUserId());
        preference.setRevokedTime(new Date());
        preference.setRevokeReason(reason);
        preference.setRevokeRequestId(validRequestId);
        preference.setRevokeRequestHash(requestHash);
        try {
            if (preferenceMapper.updateById(preference) != 1) {
                throw new NailBusinessException(NailErrorCode.CUSTOMER_PREFERENCE_STATE_INVALID);
            }
        } catch (DuplicateKeyException conflict) {
            NailCustomerPreference raced = findByRevokeRequest(tenantId, validRequestId);
            if (raced != null) {
                return repeatedRevoke(raced, customerId, preferenceId, requestHash);
            }
            throw conflict;
        }
        return toVo(preference);
    }

    private NailCustomerPreference findByCreateRequest(String tenantId, String requestId) {
        return preferenceMapper.selectOne(Wrappers.<NailCustomerPreference>lambdaQuery()
            .eq(NailCustomerPreference::getTenantId, tenantId)
            .eq(NailCustomerPreference::getCreateRequestId, requestId)
            .last("limit 1"), false);
    }

    private NailCustomerPreference findByRevokeRequest(String tenantId, String requestId) {
        return preferenceMapper.selectOne(Wrappers.<NailCustomerPreference>lambdaQuery()
            .eq(NailCustomerPreference::getTenantId, tenantId)
            .eq(NailCustomerPreference::getRevokeRequestId, requestId)
            .last("limit 1"), false);
    }

    private CustomerPreferenceVo repeatedCreate(NailCustomerPreference preference, Long customerId,
                                                String requestHash) {
        if (!customerId.equals(preference.getCustomerId())
            || !requestHash.equals(preference.getCreateRequestHash())) {
            throw new NailBusinessException(NailErrorCode.CUSTOMER_PREFERENCE_REQUEST_CONFLICT);
        }
        return toVo(preference);
    }

    private CustomerPreferenceVo repeatedRevoke(NailCustomerPreference preference, Long customerId,
                                                Long preferenceId, String requestHash) {
        if (!customerId.equals(preference.getCustomerId()) || !preferenceId.equals(preference.getId())
            || !requestHash.equals(preference.getRevokeRequestHash())) {
            throw new NailBusinessException(NailErrorCode.CUSTOMER_PREFERENCE_REQUEST_CONFLICT);
        }
        return toVo(preference);
    }

    private void requireCustomer(String tenantId, Long customerId) {
        NailCustomerProfile customer = customerMapper.selectOne(Wrappers.<NailCustomerProfile>lambdaQuery()
            .eq(NailCustomerProfile::getTenantId, tenantId)
            .eq(NailCustomerProfile::getId, customerId)
            .last("limit 1"), false);
        if (customer == null) {
            throw new NailBusinessException(NailErrorCode.CUSTOMER_NOT_FOUND);
        }
    }

    private String requireBooking() {
        return featureGuard.requireFeature(NailConstants.FEATURE_BOOKING);
    }

    private static CustomerPreferenceVo toVo(NailCustomerPreference preference) {
        return CustomerPreferenceVo.builder()
            .id(preference.getId()).customerId(preference.getCustomerId())
            .preferenceKey(preference.getPreferenceKey()).preferenceValue(preference.getPreferenceValue())
            .sourceType(preference.getSourceType()).sourceChannel(preference.getSourceChannel())
            .sourceReference(preference.getSourceReference()).status(preference.getStatus())
            .confirmedBy(preference.getConfirmedBy()).confirmedTime(preference.getConfirmedTime())
            .revokedBy(preference.getRevokedBy()).revokedTime(preference.getRevokedTime())
            .revokeReason(preference.getRevokeReason())
            .createTime(preference.getCreateTime()).updateTime(preference.getUpdateTime()).build();
    }

    private static String clean(String value) {
        return StringUtils.defaultString(value).trim();
    }
}
