package org.ruoyi.nail.customer.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.utils.StringUtils;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.customer.domain.ChannelContactStatus;
import org.ruoyi.nail.customer.domain.ContactOperationType;
import org.ruoyi.nail.customer.domain.CustomerChannelBindingStatus;
import org.ruoyi.nail.customer.domain.NailChannelUser;
import org.ruoyi.nail.customer.domain.NailContactOperation;
import org.ruoyi.nail.customer.domain.NailCustomerChannelBinding;
import org.ruoyi.nail.customer.domain.NailCustomerProfile;
import org.ruoyi.nail.customer.dto.ChangeContactStatusRequest;
import org.ruoyi.nail.customer.dto.ContactOperationReasonRequest;
import org.ruoyi.nail.customer.dto.ContactOperationVo;
import org.ruoyi.nail.customer.dto.ContactQuery;
import org.ruoyi.nail.customer.dto.ContactVo;
import org.ruoyi.nail.customer.dto.MergeContactIdentityRequest;
import org.ruoyi.nail.customer.mapper.NailChannelUserMapper;
import org.ruoyi.nail.customer.mapper.NailContactOperationMapper;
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

import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ContactGovernanceService {
    private static final int MAX_AUDIT_ROWS = 100;

    /** 列表缺省页大小兜底：pageSize 缺省时回落 20 条（与前端分页默认一致），避免 PageQuery 默认的"查全部"。 */
    private static final int DEFAULT_PAGE_SIZE = 20;

    private final NailChannelUserMapper channelUserMapper;
    private final NailCustomerChannelBindingMapper bindingMapper;
    private final NailCustomerProfileMapper customerMapper;
    private final NailContactOperationMapper operationMapper;
    private final TenantFeatureGuard featureGuard;
    private final NailOperatorProvider operatorProvider;

    public TableDataInfo<ContactVo> list(ContactQuery query, PageQuery pageQuery) {
        String tenantId = requireBooking();
        validateQuery(query);
        List<Long> customerContactIds = null;
        if (query.getCustomerId() != null) {
            customerContactIds = bindingMapper.selectList(Wrappers.<NailCustomerChannelBinding>lambdaQuery()
                    .eq(NailCustomerChannelBinding::getTenantId, tenantId)
                    .eq(NailCustomerChannelBinding::getCustomerId, query.getCustomerId())
                    .eq(NailCustomerChannelBinding::getStatus, CustomerChannelBindingStatus.ACTIVE))
                .stream().map(NailCustomerChannelBinding::getChannelUserId).toList();
            if (customerContactIds.isEmpty()) {
                Page<NailChannelUser> empty = pageQuery.build();
                empty.setRecords(List.of());
                empty.setTotal(0);
                return TableDataInfo.build(empty.convert(item -> null));
            }
        }
        Page<NailChannelUser> page = channelUserMapper.selectPage(
            NailPageQueries.withDefaultSize(pageQuery, DEFAULT_PAGE_SIZE).build(),
            Wrappers.<NailChannelUser>lambdaQuery()
                .eq(NailChannelUser::getTenantId, tenantId)
                .and(StringUtils.isNotBlank(query.getKeyword()), wrapper -> wrapper
                    .like(NailChannelUser::getNickname, query.getKeyword())
                    .or().like(NailChannelUser::getExternalUserId, query.getKeyword())
                    .or().like(NailChannelUser::getPhoneMasked, query.getKeyword()))
                .eq(StringUtils.isNotBlank(query.getChannelCode()), NailChannelUser::getChannelCode,
                    query.getChannelCode())
                .eq(StringUtils.isNotBlank(query.getStatus()), NailChannelUser::getStatus, query.getStatus())
                .in(customerContactIds != null, NailChannelUser::getId, customerContactIds)
                .orderByDesc(NailChannelUser::getUpdateTime)
                .orderByDesc(NailChannelUser::getId));
        Map<Long, NailCustomerChannelBinding> bindings = bindings(tenantId,
            page.getRecords().stream().map(NailChannelUser::getId).toList());
        Map<Long, NailCustomerProfile> customers = customers(tenantId, bindings.values().stream()
            .filter(binding -> CustomerChannelBindingStatus.ACTIVE.equals(binding.getStatus()))
            .map(NailCustomerChannelBinding::getCustomerId).filter(Objects::nonNull).distinct().toList());
        return TableDataInfo.build(page.convert(contact -> {
            NailCustomerChannelBinding binding = bindings.get(contact.getId());
            NailCustomerProfile customer = binding == null ? null : customers.get(binding.getCustomerId());
            return toVo(contact, binding, customer);
        }));
    }

    public ContactVo get(Long contactId) {
        String tenantId = requireBooking();
        NailChannelUser contact = requireContact(tenantId, contactId);
        return toVo(tenantId, contact);
    }

    public List<ContactOperationVo> operations(Long contactId) {
        String tenantId = requireBooking();
        requireContact(tenantId, contactId);
        return operationMapper.selectList(Wrappers.<NailContactOperation>lambdaQuery()
                .eq(NailContactOperation::getTenantId, tenantId)
                .eq(NailContactOperation::getChannelUserId, contactId)
                .orderByDesc(NailContactOperation::getCreateTime)
                .orderByDesc(NailContactOperation::getId)
                .last("limit " + MAX_AUDIT_ROWS))
            .stream().map(ContactGovernanceService::toOperationVo).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public ContactVo changeStatus(Long contactId, String requestId, ChangeContactStatusRequest request) {
        String tenantId = requireBooking();
        String validRequestId = NailRequestIds.requireValid(requestId);
        String toStatus = request.status().trim().toUpperCase(Locale.ROOT);
        String reason = request.reason().trim();
        String requestHash = ContactRequestHasher.action(contactId, ContactOperationType.STATUS_CHANGE,
            toStatus, reason);
        NailContactOperation repeated = findOperation(tenantId, validRequestId);
        if (repeated != null) {
            return repeated(repeated, contactId, ContactOperationType.STATUS_CHANGE, null, requestHash, tenantId);
        }
        NailChannelUser contact = requireContactForUpdate(tenantId, contactId);
        validateTransition(contact.getStatus(), toStatus);
        Long operatorId = operatorProvider.currentUserId();
        Date now = new Date();
        if (channelUserMapper.updateStatus(tenantId, contactId, contact.getStatus(), toStatus, operatorId, now) != 1) {
            throw new NailBusinessException(NailErrorCode.CONTACT_STATE_INVALID);
        }
        insertOperation(tenantId, validRequestId, requestHash, ContactOperationType.STATUS_CHANGE,
            contactId, contact.getStatus(), toStatus, null, null, reason, operatorId, null);
        contact.setStatus(toStatus);
        contact.setUpdateBy(operatorId);
        contact.setUpdateTime(now);
        return toVo(tenantId, contact);
    }

    @Transactional(rollbackFor = Exception.class)
    public ContactVo mergeIdentity(Long contactId, String requestId, MergeContactIdentityRequest request) {
        String tenantId = requireBooking();
        String validRequestId = NailRequestIds.requireValid(requestId);
        String reason = request.reason().trim();
        String requestHash = ContactRequestHasher.action(contactId, ContactOperationType.MERGE_IDENTITY,
            request.customerId(), reason);
        NailContactOperation repeated = findOperation(tenantId, validRequestId);
        if (repeated != null) {
            return repeated(repeated, contactId, ContactOperationType.MERGE_IDENTITY, null, requestHash, tenantId);
        }
        NailChannelUser contact = requireContactForUpdate(tenantId, contactId);
        if (!ChannelContactStatus.canOwnCustomerProfile(contact.getStatus())) {
            throw new NailBusinessException(NailErrorCode.CONTACT_STATE_INVALID,
                "只有线索或客户联系人可以关联客户档案");
        }
        requireCustomer(tenantId, request.customerId());
        NailCustomerChannelBinding binding = bindingMapper.selectForUpdate(tenantId, contactId);
        if (binding != null && CustomerChannelBindingStatus.ACTIVE.equals(binding.getStatus())) {
            throw new NailBusinessException(NailErrorCode.CONTACT_BINDING_CONFLICT,
                Objects.equals(binding.getCustomerId(), request.customerId())
                    ? "该渠道身份已关联此客户" : "该渠道身份已关联其他客户，请先解除绑定");
        }
        Long operatorId = operatorProvider.currentUserId();
        Date now = new Date();
        activateBinding(tenantId, contactId, request.customerId(), reason, operatorId, now, binding);
        insertOperation(tenantId, validRequestId, requestHash, ContactOperationType.MERGE_IDENTITY,
            contactId, contact.getStatus(), contact.getStatus(), null, request.customerId(), reason, operatorId, null);
        return toVo(tenantId, contact);
    }

    @Transactional(rollbackFor = Exception.class)
    public ContactVo unbindIdentity(Long contactId, String requestId, ContactOperationReasonRequest request) {
        String tenantId = requireBooking();
        String validRequestId = NailRequestIds.requireValid(requestId);
        String reason = request.reason().trim();
        String requestHash = ContactRequestHasher.action(contactId, ContactOperationType.UNBIND_IDENTITY,
            "", reason);
        NailContactOperation repeated = findOperation(tenantId, validRequestId);
        if (repeated != null) {
            return repeated(repeated, contactId, ContactOperationType.UNBIND_IDENTITY, null, requestHash, tenantId);
        }
        NailChannelUser contact = requireContactForUpdate(tenantId, contactId);
        NailCustomerChannelBinding binding = bindingMapper.selectForUpdate(tenantId, contactId);
        if (binding == null || !CustomerChannelBindingStatus.ACTIVE.equals(binding.getStatus())) {
            throw new NailBusinessException(NailErrorCode.CONTACT_BINDING_CONFLICT, "该渠道身份当前未绑定客户");
        }
        Long operatorId = operatorProvider.currentUserId();
        Date now = new Date();
        deactivateBinding(binding, reason, operatorId, now);
        insertOperation(tenantId, validRequestId, requestHash, ContactOperationType.UNBIND_IDENTITY,
            contactId, contact.getStatus(), contact.getStatus(), binding.getCustomerId(), null,
            reason, operatorId, null);
        return toVo(tenantId, contact);
    }

    @Transactional(rollbackFor = Exception.class)
    public ContactVo rollback(Long contactId, Long operationId, String requestId,
                              ContactOperationReasonRequest request) {
        String tenantId = requireBooking();
        String validRequestId = NailRequestIds.requireValid(requestId);
        String reason = request.reason().trim();
        String requestHash = ContactRequestHasher.action(contactId, ContactOperationType.ROLLBACK,
            operationId, reason);
        NailContactOperation repeated = findOperation(tenantId, validRequestId);
        if (repeated != null) {
            return repeated(repeated, contactId, ContactOperationType.ROLLBACK, operationId, requestHash, tenantId);
        }
        NailContactOperation original = operationMapper.selectForUpdate(tenantId, operationId);
        if (original == null || !contactId.equals(original.getChannelUserId())) {
            throw new NailBusinessException(NailErrorCode.CONTACT_OPERATION_NOT_FOUND);
        }
        if (ContactOperationType.ROLLBACK.equals(original.getOperation()) || original.getRolledBackById() != null) {
            throw new NailBusinessException(NailErrorCode.CONTACT_ROLLBACK_INVALID);
        }
        NailChannelUser contact = requireContactForUpdate(tenantId, contactId);
        Long operatorId = operatorProvider.currentUserId();
        Date now = new Date();
        Long sourceCustomerId = null;
        Long targetCustomerId = null;
        switch (original.getOperation()) {
            case ContactOperationType.STATUS_CHANGE -> rollbackStatus(tenantId, contact, original, operatorId, now);
            case ContactOperationType.MERGE_IDENTITY -> {
                NailCustomerChannelBinding binding = requireActiveBinding(tenantId, contactId,
                    original.getTargetCustomerId());
                sourceCustomerId = binding.getCustomerId();
                deactivateBinding(binding, reason, operatorId, now);
            }
            case ContactOperationType.UNBIND_IDENTITY -> {
                NailCustomerChannelBinding binding = bindingMapper.selectForUpdate(tenantId, contactId);
                if (binding == null || !CustomerChannelBindingStatus.UNBOUND.equals(binding.getStatus())
                    || !Objects.equals(binding.getCustomerId(), original.getSourceCustomerId())) {
                    throw new NailBusinessException(NailErrorCode.CONTACT_ROLLBACK_INVALID,
                        "渠道身份绑定已被后续操作修改，不能回滚");
                }
                requireCustomer(tenantId, original.getSourceCustomerId());
                activateBinding(tenantId, contactId, original.getSourceCustomerId(),
                    "回滚解绑：" + reason, operatorId, now, binding);
                targetCustomerId = original.getSourceCustomerId();
            }
            default -> throw new NailBusinessException(NailErrorCode.CONTACT_ROLLBACK_INVALID);
        }
        NailContactOperation rollback = insertOperation(tenantId, validRequestId, requestHash,
            ContactOperationType.ROLLBACK, contactId, original.getToStatus(), original.getFromStatus(),
            sourceCustomerId, targetCustomerId, reason, operatorId, original.getId());
        if (operationMapper.markRolledBack(tenantId, original.getId(), rollback.getId()) != 1) {
            throw new NailBusinessException(NailErrorCode.CONTACT_ROLLBACK_INVALID);
        }
        return toVo(tenantId, contact);
    }

    private ContactVo repeated(NailContactOperation operation, Long contactId, String expectedOperation,
                               Long rollbackOfId, String requestHash, String tenantId) {
        if (!contactId.equals(operation.getChannelUserId()) || !expectedOperation.equals(operation.getOperation())
            || !Objects.equals(rollbackOfId, operation.getRollbackOfId())
            || !requestHash.equals(operation.getRequestHash())) {
            throw new NailBusinessException(NailErrorCode.CONTACT_REQUEST_CONFLICT);
        }
        return toVo(tenantId, requireContact(tenantId, contactId));
    }

    private void rollbackStatus(String tenantId, NailChannelUser contact, NailContactOperation original,
                                Long operatorId, Date now) {
        if (!Objects.equals(contact.getStatus(), original.getToStatus())
            || channelUserMapper.updateStatus(tenantId, contact.getId(), original.getToStatus(),
            original.getFromStatus(), operatorId, now) != 1) {
            throw new NailBusinessException(NailErrorCode.CONTACT_ROLLBACK_INVALID,
                "联系人状态已被后续操作修改，不能回滚");
        }
        contact.setStatus(original.getFromStatus());
        contact.setUpdateBy(operatorId);
        contact.setUpdateTime(now);
    }

    private NailCustomerChannelBinding requireActiveBinding(String tenantId, Long contactId, Long customerId) {
        NailCustomerChannelBinding binding = bindingMapper.selectForUpdate(tenantId, contactId);
        if (binding == null || !CustomerChannelBindingStatus.ACTIVE.equals(binding.getStatus())
            || !Objects.equals(binding.getCustomerId(), customerId)) {
            throw new NailBusinessException(NailErrorCode.CONTACT_ROLLBACK_INVALID,
                "渠道身份绑定已被后续操作修改，不能回滚");
        }
        return binding;
    }

    private void activateBinding(String tenantId, Long contactId, Long customerId, String reason,
                                 Long operatorId, Date now, NailCustomerChannelBinding binding) {
        if (binding == null) {
            binding = new NailCustomerChannelBinding();
            binding.setTenantId(tenantId);
            binding.setChannelUserId(contactId);
            binding.setCustomerId(customerId);
            binding.setStatus(CustomerChannelBindingStatus.ACTIVE);
            binding.setVersion(0);
            binding.setBoundReason(reason);
            binding.setBoundBy(operatorId);
            binding.setBoundTime(now);
            binding.setUnboundReason("");
            binding.setDelFlag("0");
            binding.setCreateBy(operatorId);
            binding.setCreateTime(now);
            try {
                bindingMapper.insert(binding);
                return;
            } catch (DuplicateKeyException race) {
                throw new NailBusinessException(NailErrorCode.CONTACT_BINDING_CONFLICT,
                    "渠道身份绑定已被其他操作修改，请刷新后重试");
            }
        }
        binding.setCustomerId(customerId);
        binding.setStatus(CustomerChannelBindingStatus.ACTIVE);
        binding.setBoundReason(reason);
        binding.setBoundBy(operatorId);
        binding.setBoundTime(now);
        binding.setUnboundReason("");
        binding.setUnboundBy(null);
        binding.setUnboundTime(null);
        binding.setUpdateBy(operatorId);
        binding.setUpdateTime(now);
        if (bindingMapper.updateById(binding) != 1) {
            throw new NailBusinessException(NailErrorCode.CONTACT_BINDING_CONFLICT);
        }
    }

    private void deactivateBinding(NailCustomerChannelBinding binding, String reason, Long operatorId, Date now) {
        binding.setStatus(CustomerChannelBindingStatus.UNBOUND);
        binding.setUnboundReason(reason);
        binding.setUnboundBy(operatorId);
        binding.setUnboundTime(now);
        binding.setUpdateBy(operatorId);
        binding.setUpdateTime(now);
        if (bindingMapper.updateById(binding) != 1) {
            throw new NailBusinessException(NailErrorCode.CONTACT_BINDING_CONFLICT);
        }
    }

    private NailContactOperation insertOperation(String tenantId, String requestId, String requestHash,
                                                  String operation, Long contactId, String fromStatus,
                                                  String toStatus, Long sourceCustomerId, Long targetCustomerId,
                                                  String reason, Long operatorId, Long rollbackOfId) {
        NailContactOperation audit = new NailContactOperation();
        audit.setTenantId(tenantId);
        audit.setRequestId(requestId);
        audit.setRequestHash(requestHash);
        audit.setOperation(operation);
        audit.setChannelUserId(contactId);
        audit.setFromStatus(fromStatus);
        audit.setToStatus(toStatus);
        audit.setSourceCustomerId(sourceCustomerId);
        audit.setTargetCustomerId(targetCustomerId);
        audit.setReason(reason);
        audit.setOperatorId(operatorId);
        audit.setRollbackOfId(rollbackOfId);
        audit.setCreateTime(new Date());
        try {
            operationMapper.insert(audit);
        } catch (DuplicateKeyException conflict) {
            throw new NailBusinessException(NailErrorCode.CONTACT_REQUEST_CONFLICT);
        }
        return audit;
    }

    private NailContactOperation findOperation(String tenantId, String requestId) {
        return operationMapper.selectOne(Wrappers.<NailContactOperation>lambdaQuery()
            .eq(NailContactOperation::getTenantId, tenantId)
            .eq(NailContactOperation::getRequestId, requestId)
            .last("limit 1"), false);
    }

    private NailChannelUser requireContact(String tenantId, Long contactId) {
        NailChannelUser contact = channelUserMapper.selectOne(Wrappers.<NailChannelUser>lambdaQuery()
            .eq(NailChannelUser::getTenantId, tenantId)
            .eq(NailChannelUser::getId, contactId)
            .last("limit 1"), false);
        if (contact == null) {
            throw new NailBusinessException(NailErrorCode.CONTACT_NOT_FOUND);
        }
        return contact;
    }

    private NailChannelUser requireContactForUpdate(String tenantId, Long contactId) {
        NailChannelUser contact = channelUserMapper.selectForUpdate(tenantId, contactId);
        if (contact == null) {
            throw new NailBusinessException(NailErrorCode.CONTACT_NOT_FOUND);
        }
        return contact;
    }

    private NailCustomerProfile requireCustomer(String tenantId, Long customerId) {
        NailCustomerProfile customer = customerMapper.selectOne(Wrappers.<NailCustomerProfile>lambdaQuery()
            .eq(NailCustomerProfile::getTenantId, tenantId)
            .eq(NailCustomerProfile::getId, customerId)
            .eq(NailCustomerProfile::getStatus, "ACTIVE")
            .last("limit 1"), false);
        if (customer == null) {
            throw new NailBusinessException(NailErrorCode.CUSTOMER_NOT_FOUND);
        }
        return customer;
    }

    private ContactVo toVo(String tenantId, NailChannelUser contact) {
        NailCustomerChannelBinding binding = bindingMapper.selectOne(
            Wrappers.<NailCustomerChannelBinding>lambdaQuery()
                .eq(NailCustomerChannelBinding::getTenantId, tenantId)
                .eq(NailCustomerChannelBinding::getChannelUserId, contact.getId())
                .last("limit 1"), false);
        NailCustomerProfile customer = binding != null
            && CustomerChannelBindingStatus.ACTIVE.equals(binding.getStatus())
            ? customerMapper.selectOne(Wrappers.<NailCustomerProfile>lambdaQuery()
                .eq(NailCustomerProfile::getTenantId, tenantId)
                .eq(NailCustomerProfile::getId, binding.getCustomerId())
                .last("limit 1"), false) : null;
        return toVo(contact, binding, customer);
    }

    private Map<Long, NailCustomerChannelBinding> bindings(String tenantId, List<Long> contactIds) {
        if (contactIds.isEmpty()) {
            return Map.of();
        }
        return bindingMapper.selectList(Wrappers.<NailCustomerChannelBinding>lambdaQuery()
                .eq(NailCustomerChannelBinding::getTenantId, tenantId)
                .in(NailCustomerChannelBinding::getChannelUserId, contactIds))
            .stream().collect(Collectors.toMap(NailCustomerChannelBinding::getChannelUserId,
                Function.identity()));
    }

    private Map<Long, NailCustomerProfile> customers(String tenantId, List<Long> customerIds) {
        if (customerIds.isEmpty()) {
            return Map.of();
        }
        return customerMapper.selectList(Wrappers.<NailCustomerProfile>lambdaQuery()
                .eq(NailCustomerProfile::getTenantId, tenantId)
                .in(NailCustomerProfile::getId, customerIds))
            .stream().collect(Collectors.toMap(NailCustomerProfile::getId, Function.identity()));
    }

    private void validateQuery(ContactQuery query) {
        if (StringUtils.isNotBlank(query.getStatus()) && !ChannelContactStatus.isValid(query.getStatus())) {
            throw new NailBusinessException(NailErrorCode.CUSTOMER_INPUT_INVALID, "联系人状态不正确");
        }
    }

    private void validateTransition(String fromStatus, String toStatus) {
        if (!ChannelContactStatus.isValid(toStatus) || !ChannelContactStatus.canTransition(fromStatus, toStatus)) {
            throw new NailBusinessException(NailErrorCode.CONTACT_STATE_INVALID,
                "联系人不能从 " + fromStatus + " 变更为 " + toStatus);
        }
    }

    private String requireBooking() {
        return featureGuard.requireFeature(NailConstants.FEATURE_BOOKING);
    }

    private static ContactVo toVo(NailChannelUser contact, NailCustomerChannelBinding binding,
                                  NailCustomerProfile customer) {
        boolean activeBinding = binding != null && CustomerChannelBindingStatus.ACTIVE.equals(binding.getStatus());
        return ContactVo.builder()
            .id(contact.getId()).channelCode(contact.getChannelCode())
            .externalUserId(contact.getExternalUserId()).unionId(contact.getUnionId())
            .nickname(contact.getNickname()).avatarUrl(contact.getAvatarUrl())
            .phoneMasked(contact.getPhoneMasked()).status(contact.getStatus())
            .customerId(activeBinding && customer != null ? customer.getId() : null)
            .customerName(activeBinding && customer != null ? customer.getName() : "")
            .bindingStatus(binding == null ? "" : binding.getStatus())
            .createTime(contact.getCreateTime()).updateTime(contact.getUpdateTime()).build();
    }

    private static ContactOperationVo toOperationVo(NailContactOperation operation) {
        return ContactOperationVo.builder()
            .id(operation.getId()).operation(operation.getOperation())
            .channelUserId(operation.getChannelUserId())
            .fromStatus(operation.getFromStatus()).toStatus(operation.getToStatus())
            .sourceCustomerId(operation.getSourceCustomerId()).targetCustomerId(operation.getTargetCustomerId())
            .reason(operation.getReason()).operatorId(operation.getOperatorId())
            .rollbackOfId(operation.getRollbackOfId()).rolledBackById(operation.getRolledBackById())
            .createTime(operation.getCreateTime()).build();
    }
}
