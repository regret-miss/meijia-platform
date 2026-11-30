package org.ruoyi.nail.consumer.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.consumer.merge.*;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Tag("dev")
class NailConsumerMergeControllerTest {
    private final ConsumerMergeRequestService requests=mock(ConsumerMergeRequestService.class);
    private final ConsumerMergeAssessmentService assessments=mock(ConsumerMergeAssessmentService.class);
    private final ConsumerMergeExecutionService executions=mock(ConsumerMergeExecutionService.class);
    private final NailOperatorProvider operators=mock(NailOperatorProvider.class);
    private MockMvc mvc(){return MockMvcBuilders.standaloneSetup(new NailConsumerMergeController(requests,assessments,executions,operators)).build();}

    @Test void executeUsesAuthenticatedTenantAndActorAndDoesNotExposeExecutionJournal() throws Exception {
        try(var tenant=mockStatic(TenantHelper.class)) {
            tenant.when(TenantHelper::getTenantId).thenReturn("tenant-a"); when(operators.currentUserId()).thenReturn(88L);
            var view=new ConsumerMergeRequestService.ReviewView("701","801","802","EXECUTED",1,"DUAL_IDENTITY_CONFIRMED",null,null);
            when(requests.review("tenant-a",701L)).thenReturn(view);
            mvc().perform(post("/nail/consumer-merges/701/execute").header("X-Request-Id","admin-execute-001")
                .contentType(MediaType.APPLICATION_JSON).content("{\"version\":0,\"digest\":\""+"a".repeat(64)+"\",\"tenantId\":\"tenant-b\",\"actorId\":999}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.id").value("701"))
                .andExpect(jsonPath("$.data.status").value("EXECUTED")).andExpect(jsonPath("$.data.targetEpoch").doesNotExist());
            verify(executions).execute("tenant-a",88L,701L,0,"a".repeat(64),"admin-execute-001");
        }
    }

    @Test void invalidDigestMissingTraceAndUnknownRollbackReasonNeverReachExecution() throws Exception {
        mvc().perform(post("/nail/consumer-merges/701/execute").header("X-Request-Id","admin-execute-001")
            .contentType(MediaType.APPLICATION_JSON).content("{\"version\":0,\"digest\":\"bad\"}"))
            .andExpect(status().isBadRequest());
        mvc().perform(post("/nail/consumer-merges/701/execute").contentType(MediaType.APPLICATION_JSON)
            .content("{\"version\":0,\"digest\":\""+"a".repeat(64)+"\"}"))
            .andExpect(status().isBadRequest());
        mvc().perform(post("/nail/consumer-merges/701/rollback").header("X-Request-Id","admin-rollback-001")
            .contentType(MediaType.APPLICATION_JSON).content("{\"version\":1,\"reason\":\"ANY_REASON\"}"))
            .andExpect(status().isBadRequest());
        verifyNoInteractions(executions,operators);
    }

    @Test void rollbackUsesControlledReasonAndDedicatedPermissionIsDeclared() throws Exception {
        try(var tenant=mockStatic(TenantHelper.class)) {
            tenant.when(TenantHelper::getTenantId).thenReturn("tenant-a"); when(operators.currentUserId()).thenReturn(88L);
            mvc().perform(post("/nail/consumer-merges/701/rollback").header("X-Request-Id","admin-rollback-001")
                .contentType(MediaType.APPLICATION_JSON).content("{\"version\":1,\"reason\":\"USER_DISPUTE\"}"))
                .andExpect(status().isOk());
            verify(executions).rollback("tenant-a",88L,701L,1,ConsumerMergeExecutionService.RollbackReason.USER_DISPUTE,"admin-rollback-001");
        }
        assertArrayEquals(new String[]{"nail:consumer-merge:execute"},NailConsumerMergeController.class
            .getMethod("execute",Long.class,NailConsumerMergeController.Execute.class,String.class).getAnnotation(SaCheckPermission.class).value());
        assertArrayEquals(new String[]{"nail:consumer-merge:rollback"},NailConsumerMergeController.class
            .getMethod("rollback",Long.class,NailConsumerMergeController.Rollback.class,String.class).getAnnotation(SaCheckPermission.class).value());
    }
}
