package org.ruoyi.nail.customer.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.nail.customer.domain.ChannelContactStatus;
import org.ruoyi.nail.customer.domain.ContactOperationType;
import org.ruoyi.nail.customer.domain.CustomerChannelBindingStatus;
import org.ruoyi.nail.customer.domain.NailChannelUser;
import org.ruoyi.nail.customer.domain.NailContactOperation;
import org.ruoyi.nail.customer.domain.NailCustomerChannelBinding;
import org.ruoyi.nail.customer.domain.NailCustomerProfile;
import org.ruoyi.nail.customer.dto.ChangeContactStatusRequest;
import org.ruoyi.nail.customer.dto.ContactOperationReasonRequest;
import org.ruoyi.nail.customer.dto.ContactQuery;
import org.ruoyi.nail.customer.dto.ContactVo;
import org.ruoyi.nail.customer.dto.MergeContactIdentityRequest;
import org.ruoyi.nail.customer.mapper.NailChannelUserMapper;
import org.ruoyi.nail.customer.mapper.NailContactOperationMapper;
import org.ruoyi.nail.customer.mapper.NailCustomerChannelBindingMapper;
import org.ruoyi.nail.customer.mapper.NailCustomerProfileMapper;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class ContactGovernanceServiceTest {
    @Mock private NailChannelUserMapper channelUserMapper;
    @Mock private NailCustomerChannelBindingMapper bindingMapper;
    @Mock private NailCustomerProfileMapper customerMapper;
    @Mock private NailContactOperationMapper operationMapper;
    @Mock private TenantFeatureGuard featureGuard;
    @Mock private NailOperatorProvider operatorProvider;

    private ContactGovernanceService service;

    @BeforeAll
    static void metadata() {
        init(NailChannelUser.class, "contactGovernanceChannelTest");
        init(NailCustomerChannelBinding.class, "contactGovernanceBindingTest");
        init(NailCustomerProfile.class, "contactGovernanceCustomerTest");
        init(NailContactOperation.class, "contactGovernanceOperationTest");
    }

    @BeforeEach
    void setUp() {
        when(featureGuard.requireFeature("nail.booking")).thenReturn("tenant-a");
        service = new ContactGovernanceService(channelUserMapper, bindingMapper, customerMapper,
            operationMapper, featureGuard, operatorProvider);
    }

    @Test
    void statusTransitionIsTenantScopedAndAudited() {
        NailChannelUser contact = contact(ChannelContactStatus.CONTACT);
        when(operationMapper.selectOne(any(), eq(false))).thenReturn(null);
        when(channelUserMapper.selectForUpdate("tenant-a", 10L)).thenReturn(contact);
        when(channelUserMapper.updateStatus(eq("tenant-a"), eq(10L), eq(ChannelContactStatus.CONTACT),
            eq(ChannelContactStatus.LEAD), eq(7L), any())).thenReturn(1);
        when(operatorProvider.currentUserId()).thenReturn(7L);

        ContactVo result = service.changeStatus(10L, "contact-status-01",
            new ChangeContactStatusRequest("lead", "客户询问了服务价格"));

        assertEquals(ChannelContactStatus.LEAD, result.getStatus());
        ArgumentCaptor<NailContactOperation> audit = ArgumentCaptor.forClass(NailContactOperation.class);
        verify(operationMapper).insert(audit.capture());
        assertEquals("tenant-a", audit.getValue().getTenantId());
        assertEquals(ContactOperationType.STATUS_CHANGE, audit.getValue().getOperation());
        assertEquals(7L, audit.getValue().getOperatorId());
        assertEquals("客户询问了服务价格", audit.getValue().getReason());
    }

    @Test
    void contactCannotSkipLeadAndBecomeCustomerDirectly() {
        when(operationMapper.selectOne(any(), eq(false))).thenReturn(null);
        when(channelUserMapper.selectForUpdate("tenant-a", 10L))
            .thenReturn(contact(ChannelContactStatus.CONTACT));

        NailBusinessException error = assertThrows(NailBusinessException.class,
            () -> service.changeStatus(10L, "contact-status-02",
                new ChangeContactStatusRequest("CUSTOMER", "直接转客户")));

        assertEquals(NailErrorCode.CONTACT_STATE_INVALID, error.getErrorCode());
        verify(channelUserMapper, never()).updateStatus(any(), any(), any(), any(), any(), any());
    }

    @Test
    void mergeCreatesAuditedBindingWithoutMovingCustomerData() {
        NailChannelUser contact = contact(ChannelContactStatus.LEAD);
        NailCustomerProfile customer = customer();
        AtomicReference<NailCustomerChannelBinding> savedBinding = new AtomicReference<>();
        when(operationMapper.selectOne(any(), eq(false))).thenReturn(null);
        when(channelUserMapper.selectForUpdate("tenant-a", 10L)).thenReturn(contact);
        when(customerMapper.selectOne(any(), eq(false))).thenReturn(customer);
        when(bindingMapper.selectForUpdate("tenant-a", 10L)).thenReturn(null);
        when(operatorProvider.currentUserId()).thenReturn(7L);
        when(bindingMapper.insert(any(NailCustomerChannelBinding.class))).thenAnswer(invocation -> {
            NailCustomerChannelBinding binding = invocation.getArgument(0);
            binding.setId(30L);
            savedBinding.set(binding);
            return 1;
        });
        when(bindingMapper.selectOne(any(), eq(false))).thenAnswer(ignored -> savedBinding.get());

        ContactVo result = service.mergeIdentity(10L, "contact-merge-01",
            new MergeContactIdentityRequest(20L, "核对手机号后人工合并"));

        assertEquals(20L, result.getCustomerId());
        assertEquals(CustomerChannelBindingStatus.ACTIVE, result.getBindingStatus());
        ArgumentCaptor<NailContactOperation> audit = ArgumentCaptor.forClass(NailContactOperation.class);
        verify(operationMapper).insert(audit.capture());
        assertEquals(ContactOperationType.MERGE_IDENTITY, audit.getValue().getOperation());
        assertNull(audit.getValue().getSourceCustomerId());
        assertEquals(20L, audit.getValue().getTargetCustomerId());
    }

    @Test
    void mergeRejectsCustomerOutsideCurrentTenant() {
        when(operationMapper.selectOne(any(), eq(false))).thenReturn(null);
        when(channelUserMapper.selectForUpdate("tenant-a", 10L))
            .thenReturn(contact(ChannelContactStatus.LEAD));
        when(customerMapper.selectOne(any(), eq(false))).thenReturn(null);

        NailBusinessException error = assertThrows(NailBusinessException.class,
            () -> service.mergeIdentity(10L, "contact-merge-02",
                new MergeContactIdentityRequest(99L, "尝试跨租户关联")));

        assertEquals(NailErrorCode.CUSTOMER_NOT_FOUND, error.getErrorCode());
        verify(bindingMapper, never()).insert(any(NailCustomerChannelBinding.class));
    }

    @Test
    void unbindRetainsRecoverableBindingHistory() {
        NailChannelUser contact = contact(ChannelContactStatus.CUSTOMER);
        NailCustomerChannelBinding binding = binding(CustomerChannelBindingStatus.ACTIVE);
        when(operationMapper.selectOne(any(), eq(false))).thenReturn(null);
        when(channelUserMapper.selectForUpdate("tenant-a", 10L)).thenReturn(contact);
        when(bindingMapper.selectForUpdate("tenant-a", 10L)).thenReturn(binding);
        when(bindingMapper.updateById(binding)).thenReturn(1);
        when(operatorProvider.currentUserId()).thenReturn(7L);
        when(bindingMapper.selectOne(any(), eq(false))).thenReturn(binding);

        ContactVo result = service.unbindIdentity(10L, "contact-unbind-01",
            new ContactOperationReasonRequest("客户确认该账号不属于本人"));

        assertEquals(CustomerChannelBindingStatus.UNBOUND, result.getBindingStatus());
        assertNull(result.getCustomerId());
        assertEquals(20L, binding.getCustomerId());
        ArgumentCaptor<NailContactOperation> audit = ArgumentCaptor.forClass(NailContactOperation.class);
        verify(operationMapper).insert(audit.capture());
        assertEquals(20L, audit.getValue().getSourceCustomerId());
    }

    @Test
    void rollbackStatusRequiresCurrentStateToMatchOriginalResult() {
        NailContactOperation original = operation(55L, ContactOperationType.STATUS_CHANGE,
            ChannelContactStatus.CONTACT, ChannelContactStatus.LEAD);
        NailChannelUser contact = contact(ChannelContactStatus.LEAD);
        when(operationMapper.selectOne(any(), eq(false))).thenReturn(null);
        when(operationMapper.selectForUpdate("tenant-a", 55L)).thenReturn(original);
        when(channelUserMapper.selectForUpdate("tenant-a", 10L)).thenReturn(contact);
        when(channelUserMapper.updateStatus(eq("tenant-a"), eq(10L), eq(ChannelContactStatus.LEAD),
            eq(ChannelContactStatus.CONTACT), eq(7L), any())).thenReturn(1);
        when(operatorProvider.currentUserId()).thenReturn(7L);
        when(operationMapper.insert(any(NailContactOperation.class))).thenAnswer(invocation -> {
            NailContactOperation rollback = invocation.getArgument(0);
            rollback.setId(56L);
            return 1;
        });
        when(operationMapper.markRolledBack("tenant-a", 55L, 56L)).thenReturn(1);

        ContactVo result = service.rollback(10L, 55L, "contact-rollback-01",
            new ContactOperationReasonRequest("分类依据录入错误"));

        assertEquals(ChannelContactStatus.CONTACT, result.getStatus());
        verify(operationMapper).markRolledBack("tenant-a", 55L, 56L);
    }

    @Test
    void rollbackRejectsOperationSupersededByLaterStateChange() {
        NailContactOperation original = operation(55L, ContactOperationType.STATUS_CHANGE,
            ChannelContactStatus.CONTACT, ChannelContactStatus.LEAD);
        when(operationMapper.selectOne(any(), eq(false))).thenReturn(null);
        when(operationMapper.selectForUpdate("tenant-a", 55L)).thenReturn(original);
        when(channelUserMapper.selectForUpdate("tenant-a", 10L))
            .thenReturn(contact(ChannelContactStatus.CUSTOMER));
        when(operatorProvider.currentUserId()).thenReturn(7L);

        NailBusinessException error = assertThrows(NailBusinessException.class,
            () -> service.rollback(10L, 55L, "contact-rollback-02",
                new ContactOperationReasonRequest("尝试覆盖后续变更")));

        assertEquals(NailErrorCode.CONTACT_ROLLBACK_INVALID, error.getErrorCode());
        verify(operationMapper, never()).markRolledBack(any(), any(), any());
    }

    /** 缺省 pageSize 时回落 20 条，避免 PageQuery 默认的"查全部"；显式 pageSize 原样透传。 */
    @Test
    void listFallsBackToDefaultPageSizeWhenOmittedAndKeepsExplicitSize() {
        AtomicReference<Page<NailChannelUser>> sent = new AtomicReference<>();
        when(channelUserMapper.selectPage(any(), any())).thenAnswer(invocation -> {
            Page<NailChannelUser> page = invocation.getArgument(0);
            sent.set(page);
            return page;
        });

        service.list(new ContactQuery(), new PageQuery(null, 1));
        assertEquals(20, sent.get().getSize());

        service.list(new ContactQuery(), new PageQuery(100, 1));
        assertEquals(100, sent.get().getSize());
    }

    private static NailChannelUser contact(String status) {
        NailChannelUser contact = new NailChannelUser();
        contact.setId(10L);
        contact.setTenantId("tenant-a");
        contact.setChannelCode("WECHAT_WORK");
        contact.setExternalUserId("external-10");
        contact.setUnionId("");
        contact.setNickname("王女士");
        contact.setAvatarUrl("");
        contact.setPhoneMasked("138****0000");
        contact.setStatus(status);
        return contact;
    }

    private static NailCustomerProfile customer() {
        NailCustomerProfile customer = new NailCustomerProfile();
        customer.setId(20L);
        customer.setTenantId("tenant-a");
        customer.setName("王女士");
        customer.setStatus("ACTIVE");
        return customer;
    }

    private static NailCustomerChannelBinding binding(String status) {
        NailCustomerChannelBinding binding = new NailCustomerChannelBinding();
        binding.setId(30L);
        binding.setTenantId("tenant-a");
        binding.setChannelUserId(10L);
        binding.setCustomerId(20L);
        binding.setStatus(status);
        binding.setVersion(0);
        binding.setDelFlag("0");
        return binding;
    }

    private static NailContactOperation operation(Long id, String type, String from, String to) {
        NailContactOperation operation = new NailContactOperation();
        operation.setId(id);
        operation.setTenantId("tenant-a");
        operation.setOperation(type);
        operation.setChannelUserId(10L);
        operation.setFromStatus(from);
        operation.setToStatus(to);
        return operation;
    }

    private static void init(Class<?> type, String namespace) {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), namespace);
        assistant.setCurrentNamespace(namespace);
        TableInfoHelper.initTableInfo(assistant, type);
    }
}
