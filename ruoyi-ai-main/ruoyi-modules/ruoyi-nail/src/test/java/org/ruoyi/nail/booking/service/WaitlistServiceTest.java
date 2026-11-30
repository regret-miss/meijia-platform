package org.ruoyi.nail.booking.service;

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
import org.ruoyi.nail.booking.domain.NailWaitlist;
import org.ruoyi.nail.booking.dto.CreateWaitlistRequest;
import org.ruoyi.nail.booking.mapper.NailWaitlistMapper;
import org.ruoyi.nail.catalog.domain.NailServiceVariant;
import org.ruoyi.nail.catalog.mapper.NailServiceVariantMapper;
import org.ruoyi.nail.customer.domain.NailCustomerProfile;
import org.ruoyi.nail.customer.mapper.NailCustomerProfileMapper;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;
import org.ruoyi.nail.touch.service.TouchTaskPlanner;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class WaitlistServiceTest {

    @Mock private NailWaitlistMapper waitlistMapper;
    @Mock private NailCustomerProfileMapper customerMapper;
    @Mock private NailServiceVariantMapper variantMapper;
    @Mock private TenantFeatureGuard featureGuard;
    @Mock private TouchTaskPlanner touchTaskPlanner;
    @Mock private NailOperatorProvider operatorProvider;

    private WaitlistService service;

    @BeforeAll
    static void metadata() {
        init(NailWaitlist.class, "waitlistTest");
        init(NailCustomerProfile.class, "waitlistCustomerTest");
        init(NailServiceVariant.class, "waitlistVariantTest");
    }

    @BeforeEach
    void setUp() {
        when(featureGuard.requireFeature("nail.booking")).thenReturn("tenant-a");
        service = new WaitlistService(waitlistMapper, customerMapper, variantMapper, featureGuard, touchTaskPlanner,
            operatorProvider);
    }

    @Test
    void createValidatesTenantOwnedRelationsAndPersistsWaitingState() {
        when(customerMapper.selectCount(any())).thenReturn(1L);
        when(variantMapper.selectCount(any())).thenReturn(1L);
        when(waitlistMapper.insert(any(NailWaitlist.class))).thenAnswer(invocation -> {
            NailWaitlist waitlist = invocation.getArgument(0);
            waitlist.setId(30L);
            return 1;
        });

        assertEquals(30L, service.create("waitlist-create-01", request()).getId());

        ArgumentCaptor<NailWaitlist> waitlist = ArgumentCaptor.forClass(NailWaitlist.class);
        verify(waitlistMapper).insert(waitlist.capture());
        assertEquals("tenant-a", waitlist.getValue().getTenantId());
        assertEquals("WAITING", waitlist.getValue().getStatus());
    }

    /** 候补也会从接待工具池线程创建（满员分支）：有操作人时必须写进 create_by/update_by。 */
    @Test
    void operatorIsStampedOnTheWaitlistWhenTheCallerHasOne() {
        when(customerMapper.selectCount(any())).thenReturn(1L);
        when(variantMapper.selectCount(any())).thenReturn(1L);
        when(operatorProvider.currentUserId()).thenReturn(9L);
        when(waitlistMapper.insert(any(NailWaitlist.class))).thenAnswer(invocation -> {
            NailWaitlist waitlist = invocation.getArgument(0);
            waitlist.setId(31L);
            return 1;
        });

        service.create("waitlist-create-02", request());

        ArgumentCaptor<NailWaitlist> waitlist = ArgumentCaptor.forClass(NailWaitlist.class);
        verify(waitlistMapper).insert(waitlist.capture());
        assertEquals(9L, waitlist.getValue().getCreateBy());
        assertEquals(9L, waitlist.getValue().getUpdateBy());
    }

    /** 缺省 pageSize 时回落 20 条，避免 PageQuery 默认的"查全部"；显式 pageSize 原样透传。 */
    @Test
    void listFallsBackToDefaultPageSizeWhenOmittedAndKeepsExplicitSize() {
        AtomicReference<Page<NailWaitlist>> sent = new AtomicReference<>();
        when(waitlistMapper.selectPage(any(), any())).thenAnswer(invocation -> {
            Page<NailWaitlist> page = invocation.getArgument(0);
            sent.set(page);
            return page;
        });

        service.list(new PageQuery(null, 1));
        assertEquals(20, sent.get().getSize());

        service.list(new PageQuery(100, 1));
        assertEquals(100, sent.get().getSize());
    }

    private static CreateWaitlistRequest request() {
        CreateWaitlistRequest request = new CreateWaitlistRequest();
        request.setCustomerId(12L);
        request.setServiceVariantId(33L);
        request.setPreferredStartTime(Date.from(Instant.now().plus(1, ChronoUnit.DAYS)));
        request.setPreferredEndTime(Date.from(Instant.now().plus(2, ChronoUnit.DAYS)));
        return request;
    }

    private static void init(Class<?> type, String namespace) {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), namespace);
        assistant.setCurrentNamespace(namespace);
        TableInfoHelper.initTableInfo(assistant, type);
    }
}
