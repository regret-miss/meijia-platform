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
import org.ruoyi.nail.customer.domain.NailChannelUser;
import org.ruoyi.nail.customer.domain.NailCustomerChannelBinding;
import org.ruoyi.nail.customer.domain.NailCustomerProfile;
import org.ruoyi.nail.customer.dto.CreateManualCustomerRequest;
import org.ruoyi.nail.customer.dto.CustomerQuery;
import org.ruoyi.nail.customer.mapper.NailChannelUserMapper;
import org.ruoyi.nail.customer.mapper.NailCustomerChannelBindingMapper;
import org.ruoyi.nail.customer.mapper.NailCustomerProfileMapper;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;
import org.ruoyi.nail.shared.security.NailOperatorProvider;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class CustomerProfileServiceTest {

    @Mock private NailChannelUserMapper channelUserMapper;
    @Mock private NailCustomerChannelBindingMapper bindingMapper;
    @Mock private NailCustomerProfileMapper customerMapper;
    @Mock private TenantFeatureGuard featureGuard;
    @Mock private NailOperatorProvider operatorProvider;

    private CustomerProfileService service;

    @BeforeAll
    static void metadata() {
        init(NailChannelUser.class, "customerChannelTest");
        init(NailCustomerChannelBinding.class, "customerBindingTest");
        init(NailCustomerProfile.class, "customerProfileTest");
    }

    @BeforeEach
    void setUp() {
        when(featureGuard.requireFeature("nail.booking")).thenReturn("tenant-a");
        service = new CustomerProfileService(channelUserMapper, bindingMapper, customerMapper,
            featureGuard, operatorProvider);
    }

    @Test
    void manualCreatePersistsChannelIdentityAndProfileInCurrentTenant() {
        when(channelUserMapper.insert(any(NailChannelUser.class))).thenAnswer(invocation -> {
            NailChannelUser channel = invocation.getArgument(0);
            channel.setId(10L);
            return 1;
        });
        when(customerMapper.insert(any(NailCustomerProfile.class))).thenAnswer(invocation -> {
            NailCustomerProfile customer = invocation.getArgument(0);
            customer.setId(20L);
            return 1;
        });

        assertEquals(20L, service.createManual("customer-manual-01", request()).getId());

        ArgumentCaptor<NailChannelUser> channel = ArgumentCaptor.forClass(NailChannelUser.class);
        verify(channelUserMapper).insert(channel.capture());
        assertEquals("tenant-a", channel.getValue().getTenantId());
        assertEquals("MANUAL", channel.getValue().getChannelCode());
        ArgumentCaptor<NailCustomerProfile> customer = ArgumentCaptor.forClass(NailCustomerProfile.class);
        verify(customerMapper).insert(customer.capture());
        assertEquals(10L, customer.getValue().getChannelUserId());
        assertEquals(0, customer.getValue().getVisitCount());
    }

    @Test
    void sameRequestWithDifferentCustomerPayloadIsRejected() {
        NailChannelUser existing = new NailChannelUser();
        existing.setId(10L);
        existing.setRequestHash("different");
        when(channelUserMapper.selectOne(any(), eq(false))).thenReturn(existing);

        NailBusinessException error = assertThrows(NailBusinessException.class,
            () -> service.createManual("customer-manual-01", request()));

        assertEquals(NailErrorCode.BOOKING_REQUEST_CONFLICT, error.getErrorCode());
    }

    /** 缺省 pageSize 时回落 20 条，避免 PageQuery 默认的"查全部"；显式 pageSize 原样透传。 */
    @Test
    void listFallsBackToDefaultPageSizeWhenOmittedAndKeepsExplicitSize() {
        AtomicReference<Page<NailCustomerProfile>> sent = new AtomicReference<>();
        when(customerMapper.selectPage(any(), any())).thenAnswer(invocation -> {
            Page<NailCustomerProfile> page = invocation.getArgument(0);
            sent.set(page);
            return page;
        });

        service.list(new CustomerQuery(), new PageQuery(null, 1));
        assertEquals(20, sent.get().getSize());

        service.list(new CustomerQuery(), new PageQuery(100, 1));
        assertEquals(100, sent.get().getSize());
    }

    private static CreateManualCustomerRequest request() {
        CreateManualCustomerRequest request = new CreateManualCustomerRequest();
        request.setName("王女士");
        request.setPhoneMasked("138****0000");
        return request;
    }

    private static void init(Class<?> type, String namespace) {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), namespace);
        assistant.setCurrentNamespace(namespace);
        TableInfoHelper.initTableInfo(assistant, type);
    }
}
