package org.ruoyi.nail.reception.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.domain.NailDataSubjectRequest;
import org.ruoyi.nail.reception.dto.DataSubjectAuditVo;
import org.ruoyi.nail.reception.lock.ReceptionConversationLockExecutor;
import org.ruoyi.nail.reception.mapper.NailDataSubjectRequestMapper;
import org.ruoyi.nail.reception.mapper.ReceptionPrivacyDataMapper;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;

import java.util.Map;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class ReceptionPrivacyServiceTest {
    @Mock private NailDataSubjectRequestMapper requestMapper;
    @Mock private ReceptionPrivacyDataMapper dataMapper;
    @Mock private ReceptionConversationLockExecutor lockExecutor;
    @Mock private NailOperatorProvider operatorProvider;
    @Mock private TenantFeatureGuard featureGuard;

    @BeforeAll
    static void metadata() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "privacyTest");
        assistant.setCurrentNamespace("privacyTest");
        TableInfoHelper.initTableInfo(assistant, NailDataSubjectRequest.class);
    }

    @Test
    void erasureDeletesDerivedReceptionDataBeforeAnonymizingIdentityAndKeepsHashedAudit() {
        when(lockExecutor.execute(anyString(), any())).thenAnswer(invocation -> {
            Supplier<?> supplier = invocation.getArgument(1);
            return supplier.get();
        });
        when(requestMapper.selectOne(any(), eq(false))).thenReturn(null);
        when(dataMapper.selectChannelUser("tenant-a", 7L)).thenReturn(Map.of(
            "channelCode", "MOCK", "externalUserId", "private-user-id"));
        when(operatorProvider.currentUserId()).thenReturn(99L);
        when(featureGuard.requireFeature("nail.reception")).thenReturn("tenant-a");
        when(requestMapper.insert(any(NailDataSubjectRequest.class))).thenAnswer(invocation -> {
            NailDataSubjectRequest record = invocation.getArgument(0);
            record.setId(500L);
            return 1;
        });
        ReceptionPrivacyService service = new ReceptionPrivacyService(requestMapper, dataMapper, lockExecutor,
            new ReceptionProperties(), operatorProvider, featureGuard, new ObjectMapper());

        DataSubjectAuditVo result = service.erase(7L, "privacy-erase-0001", "客户已完成身份核验并要求删除");

        assertEquals("ERASE", result.requestType());
        assertEquals(64, result.subjectHash().length());
        assertEquals(64, result.evidenceHash().length());
        assertFalse(result.reason().contains("客户"));
        InOrder order = inOrder(dataMapper, requestMapper);
        order.verify(dataMapper).deleteRegressionCases("tenant-a", 7L);
        order.verify(dataMapper).deleteFeedbackTransitions("tenant-a", 7L);
        order.verify(dataMapper).deleteFeedback("tenant-a", 7L);
        order.verify(dataMapper).deleteRunSteps("tenant-a", 7L);
        order.verify(dataMapper).deleteMessages("tenant-a", 7L);
        order.verify(dataMapper).deleteConversations("tenant-a", 7L);
        order.verify(dataMapper).anonymizeCustomers("tenant-a", 7L);
        order.verify(dataMapper).anonymizeChannelUser(eq("tenant-a"), eq(7L), anyString());
        order.verify(requestMapper).insert(any(NailDataSubjectRequest.class));
    }
}
