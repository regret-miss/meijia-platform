package org.ruoyi.nail.customer.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.nail.customer.domain.CustomerPreferenceSource;
import org.ruoyi.nail.customer.domain.CustomerPreferenceStatus;
import org.ruoyi.nail.customer.domain.NailCustomerPreference;
import org.ruoyi.nail.customer.domain.NailCustomerProfile;
import org.ruoyi.nail.customer.dto.CreateCustomerPreferenceRequest;
import org.ruoyi.nail.customer.dto.CustomerPreferenceVo;
import org.ruoyi.nail.customer.dto.RevokeCustomerPreferenceRequest;
import org.ruoyi.nail.customer.mapper.NailCustomerPreferenceMapper;
import org.ruoyi.nail.customer.mapper.NailCustomerProfileMapper;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class CustomerPreferenceServiceTest {
    @Mock private NailCustomerPreferenceMapper preferenceMapper;
    @Mock private NailCustomerProfileMapper customerMapper;
    @Mock private TenantFeatureGuard featureGuard;
    @Mock private NailOperatorProvider operatorProvider;

    private CustomerPreferenceService service;

    @BeforeAll
    static void metadata() {
        init(NailCustomerPreference.class, "customerPreferenceTest");
        init(NailCustomerProfile.class, "customerPreferenceCustomerTest");
    }

    @BeforeEach
    void setUp() {
        when(featureGuard.requireFeature("nail.booking")).thenReturn("tenant-a");
        service = new CustomerPreferenceService(preferenceMapper, customerMapper,
            featureGuard, operatorProvider);
    }

    @Test
    void customerExplicitPreferenceRequiresChannelEvidence() {
        when(preferenceMapper.selectOne(any(), eq(false))).thenReturn(null);
        when(customerMapper.selectOne(any(), eq(false))).thenReturn(customer());

        NailBusinessException error = assertThrows(NailBusinessException.class,
            () -> service.create(20L, "preference-create-01",
                new CreateCustomerPreferenceRequest("PREFERRED_COLOR", "酒红色",
                    CustomerPreferenceSource.CUSTOMER_EXPLICIT, "", "")));

        assertEquals(NailErrorCode.CUSTOMER_PREFERENCE_INVALID, error.getErrorCode());
        verify(preferenceMapper, never()).insert(any(NailCustomerPreference.class));
    }

    @Test
    void staffEnteredPreferenceIsConfirmedAndAudited() {
        when(preferenceMapper.selectOne(any(), eq(false))).thenReturn(null);
        when(customerMapper.selectOne(any(), eq(false))).thenReturn(customer());
        when(operatorProvider.currentUserId()).thenReturn(7L);
        when(preferenceMapper.insert(any(NailCustomerPreference.class))).thenAnswer(invocation -> {
            NailCustomerPreference preference = invocation.getArgument(0);
            preference.setId(30L);
            return 1;
        });

        CustomerPreferenceVo result = service.create(20L, "preference-create-02",
            new CreateCustomerPreferenceRequest("nail_shape", "短方圆",
                CustomerPreferenceSource.STAFF_ENTERED, "BACKOFFICE", "到店沟通"));

        assertEquals(30L, result.getId());
        assertEquals("NAIL_SHAPE", result.getPreferenceKey());
        assertEquals(CustomerPreferenceStatus.CONFIRMED, result.getStatus());
        assertEquals(7L, result.getConfirmedBy());
        assertNotNull(result.getConfirmedTime());
    }

    @Test
    void repeatedCreateReturnsOriginalRecord() {
        CreateCustomerPreferenceRequest request = new CreateCustomerPreferenceRequest(
            "PREFERRED_COLOR", "酒红色", CustomerPreferenceSource.STAFF_ENTERED,
            "BACKOFFICE", "到店沟通");
        NailCustomerPreference existing = preference(request, "preference-create-03");
        when(preferenceMapper.selectOne(any(), eq(false))).thenReturn(existing);

        CustomerPreferenceVo result = service.create(20L, "preference-create-03", request);

        assertEquals(existing.getId(), result.getId());
        verify(customerMapper, never()).selectOne(any(), eq(false));
        verify(preferenceMapper, never()).insert(any(NailCustomerPreference.class));
    }

    @Test
    void reusedRequestIdWithDifferentPayloadIsRejected() {
        CreateCustomerPreferenceRequest original = new CreateCustomerPreferenceRequest(
            "PREFERRED_COLOR", "酒红色", CustomerPreferenceSource.STAFF_ENTERED,
            "BACKOFFICE", "到店沟通");
        NailCustomerPreference existing = preference(original, "preference-create-04");
        when(preferenceMapper.selectOne(any(), eq(false))).thenReturn(existing);

        NailBusinessException error = assertThrows(NailBusinessException.class,
            () -> service.create(20L, "preference-create-04",
                new CreateCustomerPreferenceRequest("PREFERRED_COLOR", "裸粉色",
                    CustomerPreferenceSource.STAFF_ENTERED, "BACKOFFICE", "到店沟通")));

        assertEquals(NailErrorCode.CUSTOMER_PREFERENCE_REQUEST_CONFLICT, error.getErrorCode());
    }

    @Test
    void revokeRetainsRecordAndCapturesReason() {
        NailCustomerPreference preference = preference(new CreateCustomerPreferenceRequest(
            "PREFERRED_COLOR", "酒红色", CustomerPreferenceSource.STAFF_ENTERED,
            "BACKOFFICE", "到店沟通"), "preference-create-05");
        when(preferenceMapper.selectOne(any(), eq(false))).thenReturn(null);
        when(customerMapper.selectOne(any(), eq(false))).thenReturn(customer());
        when(preferenceMapper.selectForUpdate("tenant-a", 20L, 30L)).thenReturn(preference);
        when(operatorProvider.currentUserId()).thenReturn(7L);
        when(preferenceMapper.updateById(preference)).thenReturn(1);

        CustomerPreferenceVo result = service.revoke(20L, 30L, "preference-revoke-01",
            new RevokeCustomerPreferenceRequest("客户表示不再偏好该颜色"));

        assertEquals(CustomerPreferenceStatus.REVOKED, result.getStatus());
        assertEquals("客户表示不再偏好该颜色", result.getRevokeReason());
        assertEquals(7L, result.getRevokedBy());
        assertNotNull(result.getRevokedTime());
        verify(preferenceMapper).updateById(preference);
    }

    private static NailCustomerProfile customer() {
        NailCustomerProfile customer = new NailCustomerProfile();
        customer.setId(20L);
        customer.setTenantId("tenant-a");
        customer.setStatus("ACTIVE");
        return customer;
    }

    private static NailCustomerPreference preference(CreateCustomerPreferenceRequest request,
                                                     String requestId) {
        NailCustomerPreference preference = new NailCustomerPreference();
        preference.setId(30L);
        preference.setTenantId("tenant-a");
        preference.setCustomerId(20L);
        preference.setPreferenceKey(request.preferenceKey());
        preference.setPreferenceValue(request.preferenceValue());
        preference.setSourceType(request.sourceType());
        preference.setSourceChannel(request.sourceChannel());
        preference.setSourceReference(request.sourceReference());
        preference.setStatus(CustomerPreferenceStatus.CONFIRMED);
        preference.setConfirmedBy(7L);
        preference.setCreateRequestId(requestId);
        preference.setCreateRequestHash(PreferenceRequestHasher.create(20L, request));
        preference.setVersion(0);
        preference.setDelFlag("0");
        return preference;
    }

    private static void init(Class<?> type, String namespace) {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), namespace);
        assistant.setCurrentNamespace(namespace);
        TableInfoHelper.initTableInfo(assistant, type);
    }
}
